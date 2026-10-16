package com.npjourney.journey.service;

import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.embeddable.PlaceRef;
import com.npjourney.common.embeddable.SourceInfo;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.dto.EditCommit;
import com.npjourney.journey.dto.EditCommitItem;
import com.npjourney.journey.dto.JourneyEditBase;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.entity.JourneyEditLog;
import com.npjourney.journey.entity.JourneyItem;
import com.npjourney.journey.repository.JourneyEditLogRepository;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.record.repository.EventLogRepository;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.user.entity.AppUser;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 편집·완료 처리의 DB 단계만 맡는다(외부 호출 없음). 읽기 단계(loadEditable·loadReadable)는 읽기 전용이고
 * commit·complete·uncomplete 만 쓰기 트랜잭션이다. 계산과 포트 호출은 journey.edit 가 트랜잭션 밖에서 한다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class JourneyEditService {

    static final String CLOSED_JOURNEY_MESSAGE = "종료된 여행은 수정할 수 없습니다.";

    private final JourneyRepository journeyRepository;
    private final JourneyEditLogRepository journeyEditLogRepository;
    private final EventLogRepository eventLogRepository;
    private final ApplicationEventPublisher eventPublisher;
    private final CurrentUserProvider currentUserProvider;

    /** 편집용 읽기: 존재(404) → 소유권(403) → 종료된 Journey(409) 순서로 확인한다. */
    public JourneyEditBase loadEditable(UUID journeyId) {
        Journey journey = loadOwned(journeyId);
        requireOpen(journey);
        return baseOf(journey);
    }

    /** 읽기 전용 조회(EDT-03): 존재(404) → 소유권(403)만 확인하고 종료된 Journey 도 허용한다. */
    public JourneyEditBase loadReadable(UUID journeyId) {
        return baseOf(loadOwned(journeyId));
    }

    /**
     * 편집 적용: 행 잠금 → 소유권 재확인 → 지문 검증(409) → 변경 → 편집 이력 1행 → REMOVE 이벤트 로그
     * → 편집 후 Step E 이벤트 발행(대상이 있을 때만)을 한 트랜잭션에서 처리한다.
     */
    @Transactional
    public JourneyResponseDto commit(UUID journeyId, EditCommit commit) {
        Journey journey = journeyRepository.lockByJourneyId(journeyId)
                .orElseThrow(() -> new BusinessException(ErrorCode.JOURNEY_NOT_FOUND));
        String ownerId = assertOwner(journey);
        requireOpen(journey);
        JourneyEditBase current = baseOf(journey);
        if (!current.fingerprint().equals(commit.baseFingerprint())) {
            log.warn("journey.edit.conflict journeyId={}", journeyId);
            throw editConflict();
        }

        JourneyResponseDto before = current.journey();
        boolean reasonsPending = journey.getReasonStatus() != ReasonStatus.DONE;
        List<JourneyItem> created = rewriteItems(journey, commit);
        OffsetDateTime departureTime = commit.departureTime() != null
                ? commit.departureTime()
                : journey.getDepartureTime();
        journey.recordDeparture(journey.getOriginName(), journey.getOrigin(), departureTime,
                commit.originTravelMin(), commit.originTravelEstimated(), commit.returnTravelMin(),
                commit.returnTravelEstimated());
        journeyRepository.flush();

        Set<Long> targets = regenerationTargets(journey, created, reasonsPending);
        if (!targets.isEmpty()) {
            journey.restartReasonGeneration();
        }
        JourneyResponseDto after = JourneyResponseDto.from(journey);
        JourneyEditLog saved = journeyEditLogRepository.save(JourneyEditLog.of(journey, commit.editType(),
                commit.reasonText(), JourneyEditRecords.reasonCodesOf(commit.reasonCodes()),
                JourneyEditRecords.snapshotOf(before, commit.firstChangedIndex()),
                JourneyEditRecords.snapshotOf(after, commit.firstChangedIndex())));

        String sessionId = sessionIdOf(journey);
        recordRemovals(journeyId, ownerId, sessionId, before, commit.removedByRemoveOp());
        if (!targets.isEmpty()) {
            eventPublisher.publishEvent(
                    new JourneyEditedEvent(journeyId, ownerId, sessionId, saved.getLogId(), after, targets));
        }
        return after;
    }

    /** EDT-04: 존재(404) → 소유권(403) → 종료(409) → 항목(404) 순서로 확인하고 완료 처리한다(멱등). */
    @Transactional
    public JourneyItemResponseDto complete(UUID journeyId, Long itemId) {
        JourneyItem item = loadOpenItem(journeyId, itemId);
        item.markCompleted();
        return JourneyItemResponseDto.from(item);
    }

    /** EDT-07: {@link #complete} 와 같은 검사 순서로 완료를 해제한다(멱등). */
    @Transactional
    public JourneyItemResponseDto uncomplete(UUID journeyId, Long itemId) {
        JourneyItem item = loadOpenItem(journeyId, itemId);
        item.unmarkCompleted();
        return JourneyItemResponseDto.from(item);
    }

    // ---- 읽기·검사 ----

    private Journey loadOwned(UUID journeyId) {
        Journey journey = journeyRepository.findWithItemsByJourneyId(journeyId)
                .orElseThrow(() -> new BusinessException(ErrorCode.JOURNEY_NOT_FOUND));
        assertOwner(journey);
        return journey;
    }

    private JourneyItem loadOpenItem(UUID journeyId, Long itemId) {
        Journey journey = loadOwned(journeyId);
        requireOpen(journey);
        return journey.findItem(itemId)
                .orElseThrow(() -> new BusinessException(ErrorCode.JOURNEY_ITEM_NOT_FOUND));
    }

    /** 소유권을 확인하고 소유자 id 를 돌려준다. 소유자가 없으면 누구에게나 403 이다. */
    private String assertOwner(Journey journey) {
        AppUser owner = journey.getUser();
        String ownerId = owner == null ? null : owner.getUserId();
        currentUserProvider.assertOwner(ownerId);
        return ownerId;
    }

    private static void requireOpen(Journey journey) {
        if (journey.getStatus() == JourneyStatus.COMPLETED) {
            throw closedJourney();
        }
    }

    private static JourneyEditBase baseOf(Journey journey) {
        return new JourneyEditBase(JourneyResponseDto.from(journey), sessionIdOf(journey));
    }

    private static String sessionIdOf(Journey journey) {
        SessionCondition session = journey.getSession();
        return session == null ? null : session.getSessionId();
    }

    // ---- 상태 충돌 오류(코드 교체 지점은 이 두 팩토리뿐이다) ----

    private static BusinessException closedJourney() {
        return new BusinessException(ErrorCode.INVALID_STATUS_TRANSITION, CLOSED_JOURNEY_MESSAGE);
    }

    private static BusinessException editConflict() {
        return new BusinessException(ErrorCode.EDIT_CONFLICT);
    }

    // ---- 변경 ----

    /**
     * 최종 일정(commit.items)으로 항목을 다시 쓴다. 유지 목록에 없는 행은 제거(orphanRemoval)하고, 유지 행은 순번·시각이
     * 실제로 달라질 때만 바꾸며(불필요한 UPDATE 방지), 새 행은 추가한다. 새로 만든 행을 돌려준다.
     */
    private static List<JourneyItem> rewriteItems(Journey journey, EditCommit commit) {
        Set<Long> keptIds = commit.items().stream().map(EditCommitItem::keptItemId).filter(Objects::nonNull)
                .collect(Collectors.toSet());
        List<Long> droppedIds = journey.getItems().stream().map(JourneyItem::getItemId)
                .filter(itemId -> !keptIds.contains(itemId)).toList();
        droppedIds.forEach(journey::removeItem);

        List<JourneyItem> created = new ArrayList<>();
        for (int index = 0; index < commit.items().size(); index++) {
            EditCommitItem line = commit.items().get(index);
            int seqNo = index + 1;
            if (line.keptItemId() == null) {
                created.add(addNewItem(journey, line, seqNo));
                continue;
            }
            JourneyItem item = journey.findItem(line.keptItemId())
                    .orElseThrow(() -> new BusinessException(ErrorCode.JOURNEY_ITEM_NOT_FOUND));
            updateKeptItem(item, line, seqNo);
        }
        return created;
    }

    private static JourneyItem addNewItem(Journey journey, EditCommitItem line, int seqNo) {
        JourneyItem item = JourneyItem.create(seqNo, new PlaceRef(line.placeType(), line.placeRefId()),
                line.placeName(), new GeoPoint(line.lat(), line.lng()), line.category(),
                new SourceInfo(line.source(), line.sourceUrl()), line.addedVia());
        item.schedule(line.arrivalTime(), line.departureTime(), line.durationMin(), line.travelTimeToNextMin(),
                line.travelEstimated());
        journey.addItem(item);
        return item;
    }

    private static void updateKeptItem(JourneyItem item, EditCommitItem line, int seqNo) {
        if (item.getSeqNo() != seqNo) {
            item.moveTo(seqNo);
        }
        if (!hasSameSchedule(item, line)) {
            item.schedule(line.arrivalTime(), line.departureTime(), line.durationMin(), line.travelTimeToNextMin(),
                    line.travelEstimated());
        }
    }

    private static boolean hasSameSchedule(JourneyItem item, EditCommitItem line) {
        return sameInstant(item.getArrivalTime(), line.arrivalTime())
                && sameInstant(item.getDepartureTime(), line.departureTime())
                && Objects.equals(item.getDurationMin(), line.durationMin())
                && Objects.equals(item.getTravelTimeToNextMin(), line.travelTimeToNextMin())
                && item.isTravelEstimated() == line.travelEstimated();
    }

    /** 같은 순간이면 오프셋이 달라도 같은 값으로 본다(저장된 UTC 값을 +09:00 값으로 덮어쓰지 않는다). */
    private static boolean sameInstant(OffsetDateTime stored, OffsetDateTime computed) {
        if (stored == null || computed == null) {
            return stored == computed;
        }
        return stored.isEqual(computed);
    }

    /**
     * 추천 이유를 다시 만들 항목: 새 행 전부 + (편집 전 reasonStatus 가 DONE 이 아니면) 이유가 없는 유지 행.
     * 새 행의 itemId 는 flush 뒤에 채워져 있다.
     */
    private static Set<Long> regenerationTargets(Journey journey, List<JourneyItem> created, boolean reasonsPending) {
        Set<Long> targets = new LinkedHashSet<>();
        for (JourneyItem item : journey.getItems()) {
            boolean isNew = created.contains(item);
            boolean missingReason = reasonsPending && item.getRecommendReason() == null;
            if (isNew || missingReason) {
                targets.add(item.getItemId());
            }
        }
        return targets;
    }

    // ---- 이벤트 로그 ----

    private void recordRemovals(UUID journeyId, String userId, String sessionIdOrNull, JourneyResponseDto before,
            List<Long> removedItemIds) {
        Map<Long, String> nameById = before.items().stream()
                .collect(Collectors.toMap(JourneyItemResponseDto::itemId, JourneyItemResponseDto::placeName,
                        (first, second) -> first));
        for (Long itemId : removedItemIds) {
            eventLogRepository.save(
                    JourneyEditRecords.itemRemoved(userId, sessionIdOrNull, journeyId, itemId, nameById.get(itemId)));
        }
    }
}
