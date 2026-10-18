package com.npjourney.journey.service;

import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneySummaryResponseDto;
import com.npjourney.journey.dto.StalePendingJourneyDto;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.entity.JourneyItem;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.record.repository.EventLogRepository;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.session.repository.SessionConditionRepository;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.repository.AppUserRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** Journey 저장·조회·상태·메모·추천 이유 반영 등 짧은 트랜잭션 단위의 유스케이스를 맡는다(외부 호출 없음). */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class JourneyService {

    public static final String ANOTHER_IN_PROGRESS_MESSAGE = "이미 진행 중인 여행이 있습니다.";

    private final JourneyRepository journeyRepository;
    private final AppUserRepository appUserRepository;
    private final SessionConditionRepository sessionConditionRepository;
    private final CurrentUserProvider currentUserProvider;
    private final EventLogRepository eventLogRepository;
    private final ApplicationEventPublisher eventPublisher;

    /** 소유자 참조를 연결해 저장하고 응답 DTO 로 변환한 뒤, 커밋 후 Step E 를 위한 이벤트를 발행한다(한 트랜잭션). */
    @Transactional
    public JourneyResponseDto save(Journey journey, String userId, String sessionId) {
        AppUser owner = appUserRepository.getReferenceById(userId);
        SessionCondition session = sessionConditionRepository.getReferenceById(sessionId);
        journey.assignOwner(owner, session);
        Journey stored = journeyRepository.saveAndFlush(journey);
        JourneyResponseDto response = JourneyResponseDto.from(stored);
        eventPublisher.publishEvent(new JourneyCreatedEvent(response.journeyId(), userId, sessionId, response));
        return response;
    }

    /** JRN-02: 본인 Journey 상세. 없으면 404, 남의 것이면 403. */
    public JourneyResponseDto get(UUID journeyId) {
        return JourneyResponseDto.from(loadOwnedWithItems(journeyId));
    }

    /** JRN-03: 본인 Journey 요약 목록(최근 수정순). userId 를 주면 토큰 사용자와 같아야 한다. */
    public List<JourneySummaryResponseDto> listByUser(String requestedUserIdOrNull, JourneyStatus statusOrNull) {
        String tokenUserId = currentUserProvider.require().userId();
        if (requestedUserIdOrNull != null) {
            if (requestedUserIdOrNull.isBlank()) {
                throw new BusinessException(ErrorCode.INVALID_REQUEST);
            }
            currentUserProvider.assertOwner(requestedUserIdOrNull);
        }
        if (statusOrNull == null) {
            return journeyRepository.findSummariesByUserId(tokenUserId);
        }
        return journeyRepository.findSummariesByUserIdAndStatus(tokenUserId, statusOrNull);
    }

    /**
     * JRN-04: 계획중 → 진행중 → 종료 순서로만 상태를 바꾼다(변경 감지로 반영).
     * 토큰 사용자 행을 먼저 잠근 뒤 Journey 를 읽어 동시 시작·중복 종료를 직렬화한다(반환값은 쓰지 않는다).
     * 시작 전이는 같은 사용자의 다른 진행중 Journey 가 있으면 거절하고, 종료 전이는 같은 트랜잭션에 이벤트 행을 남기고
     * 커밋 후 프로필 승격을 위한 이벤트를 발행한다.
     */
    @Transactional
    public JourneySummaryResponseDto changeStatus(UUID journeyId, JourneyStatus next) {
        String tokenUserId = currentUserProvider.require().userId();
        appUserRepository.lockByUserId(tokenUserId);
        Journey journey = loadOwnedWithItems(journeyId);
        String ownerId = journey.getUser().getUserId();
        if (journey.getStatus() == JourneyStatus.PLANNING && next == JourneyStatus.IN_PROGRESS) {
            requireNoOtherInProgress(ownerId, journeyId);
        }
        journey.changeStatus(next);
        if (next == JourneyStatus.COMPLETED) {
            recordCompletion(journey, ownerId);
        }
        return new JourneySummaryResponseDto(journey.getJourneyId(), journey.getTitle(), journey.getRegion(),
                journey.getStatus(), journey.getStartDate(), journey.getItems().size());
    }

    /** JRN-05: 메모를 통째로 교체한다(null 이면 지움). */
    @Transactional
    public JourneyResponseDto updateMemo(UUID journeyId, String memo) {
        Journey journey = loadOwnedWithItems(journeyId);
        journey.updateMemo(memo);
        journeyRepository.flush();
        return JourneyResponseDto.from(journey);
    }

    /** Step E 성공: 맵에 있는 seqNo 의 추천 이유만 반영하고 reasonStatus 를 DONE 으로 바꾼다(시스템 호출). */
    @Transactional
    public void updateReasons(UUID journeyId, Map<Integer, String> reasonBySeqNo) {
        Optional<Journey> found = journeyRepository.findWithItemsByJourneyId(journeyId);
        if (found.isEmpty()) {
            log.warn("journey.reason.skipped journeyId={} operation=updateReasons reason=JOURNEY_NOT_FOUND", journeyId);
            return;
        }
        if (journeyRepository.hasEditLog(journeyId)) {
            log.warn("journey.reason.skipped journeyId={} operation=updateReasons reason=EDITED", journeyId);
            return;
        }
        Journey journey = found.get();
        for (JourneyItem item : journey.getItems()) {
            String reason = reasonBySeqNo.get(item.getSeqNo());
            if (reason != null) {
                item.updateReason(reason);
            }
        }
        journey.markReasonStatus(ReasonStatus.DONE);
    }

    /** Step E 실패: reasonStatus 를 FAILED 로 바꾸고 event_log 1행을 남긴다(시스템 호출, 새 트랜잭션). */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void failReasons(UUID journeyId, String userId, String sessionId, ReasonFailureCause cause) {
        Optional<Journey> found = journeyRepository.findById(journeyId);
        if (found.isEmpty()) {
            log.warn("journey.reason.skipped journeyId={} operation=failReasons reason=JOURNEY_NOT_FOUND", journeyId);
            return;
        }
        if (!journeyRepository.hasEditLog(journeyId)) {
            found.get().markReasonStatus(ReasonStatus.FAILED);
        }
        eventLogRepository.save(ReasonGenerationEvents.failed(userId, sessionId, journeyId, cause));
    }

    /**
     * 편집 후 Step E 성공: itemId 로 찾은 항목의 추천 이유만 반영하고 reasonStatus 를 DONE 으로 바꾼다.
     * 맵에만 있는 itemId 는 무시한다(시스템 호출, 사용자 컨텍스트를 읽지 않는다).
     */
    @Transactional
    public void applyEditedReasons(UUID journeyId, Map<Long, String> reasonByItemId) {
        Optional<Journey> found = journeyRepository.findWithItemsByJourneyId(journeyId);
        if (found.isEmpty()) {
            log.warn("journey.reason.skipped journeyId={} operation=applyEditedReasons reason=JOURNEY_NOT_FOUND",
                    journeyId);
            return;
        }
        Journey journey = found.get();
        for (JourneyItem item : journey.getItems()) {
            String reason = reasonByItemId.get(item.getItemId());
            if (reason != null) {
                item.updateReason(reason);
            }
        }
        journey.markReasonStatus(ReasonStatus.DONE);
    }

    /**
     * 편집 후 Step E 실패: reasonStatus 가 PENDING 일 때만 FAILED 로 바꾸고 event_log 1행을 남긴다
     * (시스템 호출, 새 트랜잭션).
     */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void failEditedReasons(UUID journeyId, String userId, String sessionId, ReasonFailureCause cause) {
        Optional<Journey> found = journeyRepository.findById(journeyId);
        if (found.isEmpty()) {
            log.warn("journey.reason.skipped journeyId={} operation=failEditedReasons reason=JOURNEY_NOT_FOUND",
                    journeyId);
            return;
        }
        Journey journey = found.get();
        if (journey.getReasonStatus() == ReasonStatus.PENDING) {
            journey.markReasonStatus(ReasonStatus.FAILED);
        }
        eventLogRepository.save(ReasonGenerationEvents.failed(userId, sessionId, journeyId, cause));
    }

    /** 기준 시각보다 오래 PENDING 인 Journey 를 오래된 순으로 읽는다(기동 시 정리용). */
    public List<StalePendingJourneyDto> findStalePendingReasons(OffsetDateTime cutoff) {
        return journeyRepository.findStalePendingReasons(ReasonStatus.PENDING, cutoff);
    }

    private void requireNoOtherInProgress(String ownerId, UUID journeyId) {
        if (journeyRepository.existsByUser_UserIdAndStatusAndJourneyIdNot(ownerId, JourneyStatus.IN_PROGRESS,
                journeyId)) {
            throw new BusinessException(ErrorCode.INVALID_STATUS_TRANSITION, ANOTHER_IN_PROGRESS_MESSAGE);
        }
    }

    /** 종료 이벤트 행을 같은 트랜잭션에 저장하고, 커밋 후 프로필 승격을 위한 이벤트를 발행한다. */
    private void recordCompletion(Journey journey, String ownerId) {
        int completedItemCount = (int) journey.getItems().stream().filter(JourneyItem::isCompleted).count();
        SessionCondition session = journey.getSession();
        String sessionIdOrNull = session == null ? null : session.getSessionId();
        eventLogRepository.save(JourneyLifecycleRecords.journeyCompleted(ownerId, sessionIdOrNull,
                journey.getJourneyId(), completedItemCount, journey.getItems().size()));
        eventPublisher.publishEvent(new JourneyCompletedEvent(journey.getJourneyId(), ownerId));
    }

    /** 항목과 함께 읽고 존재(404) → 소유권(403) 순서로 확인한다. 소유자가 없으면 누구에게나 403 이다. */
    private Journey loadOwnedWithItems(UUID journeyId) {
        Journey journey = journeyRepository.findWithItemsByJourneyId(journeyId)
                .orElseThrow(() -> new BusinessException(ErrorCode.JOURNEY_NOT_FOUND));
        AppUser owner = journey.getUser();
        currentUserProvider.assertOwner(owner == null ? null : owner.getUserId());
        return journey;
    }
}
