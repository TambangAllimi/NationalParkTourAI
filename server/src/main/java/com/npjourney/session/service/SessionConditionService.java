package com.npjourney.session.service;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.record.repository.EventLogRepository;
import com.npjourney.session.dto.RefineInputResult;
import com.npjourney.session.dto.SessionConditionRequestDto;
import com.npjourney.session.dto.SessionConditionResponseDto;
import com.npjourney.session.dto.SessionPrefillResponseDto;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.session.policy.ConditionConflict;
import com.npjourney.session.policy.ConditionMergeResult;
import com.npjourney.session.policy.QuickAnswer;
import com.npjourney.session.repository.SessionConditionRepository;
import com.npjourney.theme.entity.ThemeCard;
import com.npjourney.theme.repository.ThemeCardRepository;
import com.npjourney.user.dto.UserProfileResponseDto;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.repository.AppUserRepository;
import com.npjourney.user.repository.UserProfileRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class SessionConditionService {

    private final SessionConditionRepository sessionConditionRepository;
    private final AppUserRepository appUserRepository;
    private final ThemeCardRepository themeCardRepository;
    private final CurrentUserProvider currentUserProvider;
    private final UserProfileRepository userProfileRepository;
    private final EventLogRepository eventLogRepository;

    /** SES-01: 토큰 사용자 확인(404) → 테마 확인(404) → 새 세션 저장. 호출마다 새 세션을 만든다. */
    @Transactional
    public SessionConditionResponseDto saveForm(SessionConditionRequestDto request) {
        String userId = currentUserProvider.require().userId();
        AppUser owner = appUserRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        ThemeCard theme = findThemeOrNull(request.themeId());

        SessionCondition session = SessionCondition.create(UUID.randomUUID().toString(), owner);
        session.applyForm(request, theme);
        return SessionConditionResponseDto.from(sessionConditionRepository.save(session));
    }

    /** SES-03: 본인 세션 조회. */
    public SessionConditionResponseDto get(String sessionId) {
        return SessionConditionResponseDto.from(getOwnedSession(sessionId));
    }

    /**
     * 세션 존재(404 SESSION_NOT_FOUND) → 소유권(403 FORBIDDEN) 순서로 확인한다. SES-03·JRN-01 공용.
     * 반환된 엔티티의 LAZY 연관(user, theme)은 트랜잭션 밖에서 접근하지 않는다.
     */
    public SessionCondition getOwnedSession(String sessionId) {
        SessionCondition session = sessionConditionRepository.findById(sessionId)
                .orElseThrow(() -> new BusinessException(ErrorCode.SESSION_NOT_FOUND));
        AppUser owner = session.getUser();
        currentUserProvider.assertOwner(owner == null ? null : owner.getUserId());
        return session;
    }

    /**
     * SES-02 tx1: 세션 확인(404 → 403) → 칩 반영 → userText 가 비어 있지 않으면 refineText 저장 →
     * 칩 반영 후 현재 조건 스냅샷과 응답 DTO 를 돌려준다. 외부 호출 전에 커밋되어야 한다.
     */
    @Transactional
    public RefineInputResult applyRefineInput(String sessionId, List<QuickAnswer> quickAnswers, String userText) {
        SessionCondition session = getOwnedSession(sessionId);
        session.applyQuickAnswers(quickAnswers);
        session.applyRefineText(userText);
        return new RefineInputResult(SessionConditionResponseDto.from(session), session.toExtractedCondition());
    }

    /**
     * SES-02 tx2: 세션 재확인(404 → 403) → applied 반영 → 충돌마다 event_log(condition_conflict) 1행 → 응답 DTO.
     * 병합 결과가 비어 있어도 호출된다.
     */
    @Transactional
    public SessionConditionResponseDto applyExtractionResult(String sessionId, ConditionMergeResult merge) {
        SessionCondition session = getOwnedSession(sessionId);
        session.applyExtracted(merge.applied());
        String ownerId = session.getUser().getUserId();
        for (ConditionConflict conflict : merge.conflicts()) {
            eventLogRepository.save(ConditionConflictEvents.of(ownerId, sessionId, conflict));
        }
        return SessionConditionResponseDto.from(session);
    }

    /** USR-04: 존재(404) → 소유권(403) → 프로필(없으면 empty) + 본인 최신 세션 1건(없으면 null). */
    public SessionPrefillResponseDto prefill(String userId) {
        if (!appUserRepository.existsById(userId)) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        currentUserProvider.assertOwner(userId);
        UserProfileResponseDto profile = userProfileRepository.findById(userId)
                .map(UserProfileResponseDto::from)
                .orElseGet(UserProfileResponseDto::empty);
        SessionConditionResponseDto lastSession = sessionConditionRepository
                .findFirstByUser_UserIdOrderByCreatedAtDesc(userId)
                .map(SessionConditionResponseDto::from)
                .orElse(null);
        return new SessionPrefillResponseDto(profile, lastSession);
    }

    private ThemeCard findThemeOrNull(Long themeId) {
        if (themeId == null) {
            return null;
        }
        return themeCardRepository.findById(themeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.THEME_NOT_FOUND));
    }
}
