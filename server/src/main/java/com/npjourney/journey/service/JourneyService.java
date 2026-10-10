package com.npjourney.journey.service;

import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneySummaryResponseDto;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.record.repository.EventLogRepository;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.session.repository.SessionConditionRepository;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.repository.AppUserRepository;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Journey 저장·조회·상태·메모·추천 이유 반영 등 짧은 트랜잭션 단위의 유스케이스를 맡는다(외부 호출 없음). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class JourneyService {

    private final JourneyRepository journeyRepository;
    private final AppUserRepository appUserRepository;
    private final SessionConditionRepository sessionConditionRepository;
    private final CurrentUserProvider currentUserProvider;
    private final EventLogRepository eventLogRepository;
    private final ApplicationEventPublisher eventPublisher;

    /** 소유자 참조를 연결해 저장하고 응답 DTO 로 변환한다(한 트랜잭션). */
    @Transactional
    public JourneyResponseDto save(Journey journey, String userId, String sessionId) {
        AppUser owner = appUserRepository.getReferenceById(userId);
        SessionCondition session = sessionConditionRepository.getReferenceById(sessionId);
        journey.assignOwner(owner, session);
        Journey stored = journeyRepository.saveAndFlush(journey);
        return JourneyResponseDto.from(stored);
    }

    /** JRN-02: 본인 Journey 상세. 없으면 404, 남의 것이면 403. */
    public JourneyResponseDto get(UUID journeyId) {
        throw new UnsupportedOperationException("S4");
    }

    /** JRN-03: 본인 Journey 요약 목록(최근 수정순). userId 를 주면 토큰 사용자와 같아야 한다. */
    public List<JourneySummaryResponseDto> listByUser(String requestedUserIdOrNull, JourneyStatus statusOrNull) {
        throw new UnsupportedOperationException("S4");
    }

    /** JRN-04: 계획중 → 진행중 → 종료 순서로만 상태를 바꾼다(변경 감지로 반영). */
    @Transactional
    public JourneySummaryResponseDto changeStatus(UUID journeyId, JourneyStatus next) {
        throw new UnsupportedOperationException("S4");
    }

    /** JRN-05: 메모를 통째로 교체한다(null 이면 지움). */
    @Transactional
    public JourneyResponseDto updateMemo(UUID journeyId, String memo) {
        throw new UnsupportedOperationException("S4");
    }

    /** Step E 성공: 맵에 있는 seqNo 의 추천 이유만 반영하고 reasonStatus 를 DONE 으로 바꾼다(시스템 호출). */
    @Transactional
    public void updateReasons(UUID journeyId, Map<Integer, String> reasonBySeqNo) {
        throw new UnsupportedOperationException("S4");
    }

    /** Step E 실패: reasonStatus 를 FAILED 로 바꾸고 event_log 1행을 남긴다(시스템 호출, 새 트랜잭션). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void failReasons(UUID journeyId, String userId, String sessionId, ReasonFailureCause cause) {
        throw new UnsupportedOperationException("S4");
    }
}
