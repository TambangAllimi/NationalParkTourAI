package com.npjourney.session.service;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.session.dto.SessionConditionRequestDto;
import com.npjourney.session.dto.SessionConditionResponseDto;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.session.repository.SessionConditionRepository;
import com.npjourney.theme.entity.ThemeCard;
import com.npjourney.theme.repository.ThemeCardRepository;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.repository.AppUserRepository;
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

    private ThemeCard findThemeOrNull(Long themeId) {
        if (themeId == null) {
            return null;
        }
        return themeCardRepository.findById(themeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.THEME_NOT_FOUND));
    }
}
