package com.npjourney.journey.edit;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.EditOperationType;
import com.npjourney.common.enums.EditType;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.JourneyEditBase;
import com.npjourney.journey.dto.JourneyEditOperationDto;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneyTimingDto;
import com.npjourney.journey.edit.WorkingItem.Kind;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.engine.JourneyEngine;
import com.npjourney.pipeline.engine.StayTimePolicy;
import com.npjourney.pipeline.port.PlaceResolver;
import com.npjourney.pipeline.port.TravelTimeService;
import com.npjourney.session.entity.SessionCondition;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.ArrayList;
import java.util.List;
import org.springframework.stereotype.Component;

/**
 * 편집 재계산의 유일한 계산 함수. 미리보기와 적용이 같은 입력으로 같은 결과를 얻도록 둘 다 이 클래스만 쓴다.
 * 장소 조회·이동시간 포트를 부르므로 트랜잭션 밖에서 호출해야 한다. 이 패키지에는 트랜잭션이 없다.
 */
@Component
public class EditPlanner {

    static final String NO_TIMING_MESSAGE = "출발·귀가 정보가 없는 일정은 수정할 수 없습니다.";
    static final String EMPTY_RESULT_MESSAGE = "일정에는 최소 1곳의 장소가 있어야 합니다.";

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    /** orchestration 의 기본 귀가 마감(18:00)과 같은 값이다(그쪽 상수가 package-private 이라 복제한다). */
    private static final LocalTime DEFAULT_AVAILABLE_END = LocalTime.of(18, 0);
    private static final int BASIC_REST_MIN = 15;
    private static final int OFTEN_REST_MIN = 30;
    private static final int NO_REST_MIN = 0;
    private static final int MIN_PAIR_COUNT = 2;
    private static final TransportType DEFAULT_TRANSPORT = TransportType.PRIVATE_CAR;

    private final PlaceResolver placeResolver;
    private final TravelTimeService travelTimeService;
    private final JourneyEngine.FixedOrderScheduler scheduler;

    public EditPlanner(PlaceResolver placeResolver, TravelTimeService travelTimeService,
            StayTimePolicy stayTimePolicy) {
        this.placeResolver = placeResolver;
        this.travelTimeService = travelTimeService;
        this.scheduler = new JourneyEngine.FixedOrderScheduler(stayTimePolicy);
    }

    /**
     * 연산을 배열 순서대로 적용하고 첫 변경 위치부터 시각을 다시 배정한다.
     * 완료 접두 구간과 변경 앞 구간은 저장된 시각을 그대로 둔다.
     *
     * @param sessionOrNull 가용 종료 시각·휴식 수준을 읽을 세션, 없으면 null
     */
    public EditPlan plan(JourneyEditBase base, SessionCondition sessionOrNull,
            List<JourneyEditOperationDto> operations) {
        JourneyResponseDto journey = base.journey();
        requireSchedulable(journey);
        List<JourneyItemResponseDto> stored = journey.items();
        int frozenCount = frozenCountOf(stored);

        List<Long> removedByRemoveOp = new ArrayList<>();
        List<WorkingItem> working = stored.stream().map(EditPlanner::toKept).toList();
        for (JourneyEditOperationDto operation : operations) {
            working = EditOperationApplier.apply(working, frozenCount, operation, placeResolver::resolve);
            if (operation.type() == EditOperationType.REMOVE) {
                removedByRemoveOp.add(operation.itemId());
            }
        }
        if (working.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, EMPTY_RESULT_MESSAGE);
        }

        int firstChanged = firstChangedIndex(working, stored);
        boolean unchanged = working.size() == stored.size() && firstChanged == stored.size();
        OffsetDateTime availableEnd = availableEndOf(journey.timing(), sessionOrNull);
        JourneyTimingDto before = journey.timing();
        List<WorkingItem> items = working;
        JourneyTimingDto after = before;
        if (!unchanged) {
            TimelineDto timeline = reschedule(journey, working, firstChanged, restMinOf(stored, sessionOrNull),
                    availableEnd);
            items = applyTimeline(working, firstChanged, timeline);
            after = timingAfter(before, firstChanged, timeline);
        }
        int deltaReturnMin = (int) Duration.between(before.returnArrivalTime(), after.returnArrivalTime())
                .toMinutes();
        return new EditPlan(items, before, after, deltaReturnMin, after.returnArrivalTime().isAfter(availableEnd),
                editTypeOf(operations), firstChanged, unchanged, removedByRemoveOp, base.fingerprint(),
                availableEnd);
    }

    private static void requireSchedulable(JourneyResponseDto journey) {
        boolean schedulable = journey.timing() != null && journey.origin() != null
                && journey.timing().returnArrivalTime() != null
                && journey.items().stream().allMatch(item -> item.arrivalTime() != null
                        && item.departureTime() != null);
        if (!schedulable) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, NO_TIMING_MESSAGE);
        }
    }

    /** 마지막 완료 항목의 인덱스 + 1(없으면 0). */
    private static int frozenCountOf(List<JourneyItemResponseDto> stored) {
        int frozen = 0;
        for (int index = 0; index < stored.size(); index++) {
            if (stored.get(index).completed()) {
                frozen = index + 1;
            }
        }
        return frozen;
    }

    private static WorkingItem toKept(JourneyItemResponseDto item) {
        return new WorkingItem(item.itemId(), Kind.KEPT, item.placeType(), item.placeRefId(), item.placeName(),
                item.category(), new GeoPointDto(item.lat(), item.lng()), item.source(), item.sourceUrl(),
                item.durationMin(), item.completed(), item.recommendReason(), item.addedVia(), item.arrivalTime(),
                item.departureTime(), item.travelTimeToNextMin(), item.travelEstimated());
    }

    /** 작업 목록이 저장된 목록과 처음 달라지는 위치(한쪽이 끝나면 그 길이). */
    private static int firstChangedIndex(List<WorkingItem> working, List<JourneyItemResponseDto> stored) {
        int limit = Math.min(working.size(), stored.size());
        for (int index = 0; index < limit; index++) {
            WorkingItem item = working.get(index);
            boolean same = item.kind() == Kind.KEPT && stored.get(index).itemId().equals(item.key());
            if (!same) {
                return index;
            }
        }
        return limit;
    }

    private TimelineDto reschedule(JourneyResponseDto journey, List<WorkingItem> working, int firstChanged,
            int restMin, OffsetDateTime availableEnd) {
        GeoPointDto origin = journey.origin().point();
        boolean anchorIsVisit = firstChanged > 0;
        WorkingItem anchorItem = anchorIsVisit ? working.get(firstChanged - 1) : null;
        GeoPointDto anchorPoint = anchorIsVisit ? anchorItem.point() : origin;
        OffsetDateTime anchorTime = anchorIsVisit ? anchorItem.departureTime() : journey.timing().departureTime();

        List<JourneyEngine.FixedOrderScheduler.Visit> visits = working.subList(firstChanged, working.size()).stream()
                .map(item -> new JourneyEngine.FixedOrderScheduler.Visit(item.toCandidate(),
                        item.kind() == Kind.KEPT ? item.durationMin() : null))
                .toList();
        List<PlaceCandidateDto> matrixCandidates = new ArrayList<>();
        if (anchorIsVisit) {
            matrixCandidates.add(anchorItem.toCandidate());
        }
        visits.forEach(visit -> matrixCandidates.add(visit.place()));
        TransportType transport = journey.transport() != null ? journey.transport() : DEFAULT_TRANSPORT;
        TravelTimeMatrix matrix = travelTimeService.buildMatrix(origin, matrixCandidates, transport);
        return scheduler.schedule(new JourneyEngine.FixedOrderScheduler.Request(anchorPoint, anchorTime, anchorIsVisit, origin,
                restMin, availableEnd, visits), matrix).timeline();
    }

    /** 변경 앞 구간은 저장 값 그대로, 경계 항목은 이동만, 변경 뒤 구간은 새 시각·체류·이동으로 바꾼다. */
    private static List<WorkingItem> applyTimeline(List<WorkingItem> working, int firstChanged,
            TimelineDto timeline) {
        List<WorkingItem> items = new ArrayList<>(working.subList(0, firstChanged));
        if (firstChanged > 0) {
            WorkingItem boundary = items.get(firstChanged - 1);
            items.set(firstChanged - 1, withTravel(boundary, timeline.originTravelMin(),
                    timeline.originTravelEstimated()));
        }
        List<TimelineSlotDto> slots = timeline.slots();
        for (int offset = 0; offset < slots.size(); offset++) {
            items.add(withSlot(working.get(firstChanged + offset), slots.get(offset)));
        }
        return items;
    }

    private static WorkingItem withTravel(WorkingItem item, Integer travelTimeToNextMin, boolean travelEstimated) {
        return new WorkingItem(item.key(), item.kind(), item.placeType(), item.placeRefId(), item.placeName(),
                item.category(), item.point(), item.source(), item.sourceUrl(), item.durationMin(), item.completed(),
                item.recommendReason(), item.addedVia(), item.arrivalTime(), item.departureTime(),
                travelTimeToNextMin, travelEstimated);
    }

    private static WorkingItem withSlot(WorkingItem item, TimelineSlotDto slot) {
        return new WorkingItem(item.key(), item.kind(), item.placeType(), item.placeRefId(), item.placeName(),
                item.category(), item.point(), item.source(), item.sourceUrl(), slot.stayMin(), item.completed(),
                item.recommendReason(), item.addedVia(), slot.arrival(), slot.departure(), slot.travelToNextMin(),
                slot.travelEstimated());
    }

    /** 출발 이동은 첫 항목이 바뀐 때만 새 값이고, 귀가 이동·도착은 항상 새 값이다. 출발 시각은 불변이다. */
    private static JourneyTimingDto timingAfter(JourneyTimingDto before, int firstChanged, TimelineDto timeline) {
        boolean originChanged = firstChanged == 0;
        return new JourneyTimingDto(before.departureTime(),
                originChanged ? timeline.originTravelMin() : before.originTravelMin(),
                originChanged ? timeline.originTravelEstimated() : before.originTravelEstimated(),
                timeline.returnTravelMin(), timeline.returnTravelEstimated(), timeline.returnArrival());
    }

    /** 저장된 첫 쌍의 간격 → 항목이 1개이면 세션 휴식 수준 → 0 순서로 휴식 분을 정한다. */
    private static int restMinOf(List<JourneyItemResponseDto> stored, SessionCondition sessionOrNull) {
        if (stored.size() >= MIN_PAIR_COUNT) {
            JourneyItemResponseDto first = stored.get(0);
            JourneyItemResponseDto second = stored.get(1);
            if (first.travelTimeToNextMin() != null) {
                long gap = Duration.between(first.departureTime(), second.arrivalTime()).toMinutes()
                        - first.travelTimeToNextMin();
                return (int) Math.max(NO_REST_MIN, gap);
            }
        }
        RestLevel level = sessionOrNull == null ? null : sessionOrNull.getRestLevel();
        if (stored.size() < MIN_PAIR_COUNT && level != null) {
            return level == RestLevel.OFTEN ? OFTEN_REST_MIN : BASIC_REST_MIN;
        }
        return NO_REST_MIN;
    }

    /** 출발일(Asia/Seoul) + 세션의 가용 종료 시각(없으면 18:00). */
    private static OffsetDateTime availableEndOf(JourneyTimingDto timing, SessionCondition sessionOrNull) {
        LocalDate date = timing.departureTime().atZoneSameInstant(SEOUL).toLocalDate();
        LocalTime end = sessionOrNull != null && sessionOrNull.getAvailableTimeEnd() != null
                ? sessionOrNull.getAvailableTimeEnd()
                : DEFAULT_AVAILABLE_END;
        return date.atTime(end).atZone(SEOUL).toOffsetDateTime();
    }

    private static EditType editTypeOf(List<JourneyEditOperationDto> operations) {
        boolean onlyAdds = operations.stream().allMatch(operation -> operation.type() == EditOperationType.ADD);
        return onlyAdds ? EditType.LOCAL_ADD : EditType.MANUAL_EDIT;
    }
}
