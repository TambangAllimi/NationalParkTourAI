package com.npjourney.pipeline.engine;

import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import java.time.OffsetDateTime;
import java.util.Objects;

/**
 * 타임라인 제약(귀가 마감, 연속 이동·총 탐방 상한, 식사 창 걸림)을 검사한다.
 */
final class ConstraintValidator {

    /** 귀가 도착이 마감과 같거나 이르면 만족한다(순간 비교라 오프셋이 달라도 된다). */
    boolean meetsReturnDeadline(TimelineDto timeline, OffsetDateTime endTime) {
        return !timeline.returnArrival().isAfter(endTime);
    }

    /** 방문 간 구간(travelToNextMin) 모두가 상한 이하이면 만족한다. 출발·귀가 구간은 보지 않는다. */
    boolean meetsLegTravelLimit(TimelineDto timeline, int maxLegTravelMin) {
        return timeline.slots().stream()
                .map(TimelineSlotDto::travelToNextMin)
                .filter(Objects::nonNull)
                .allMatch(travelMin -> travelMin <= maxLegTravelMin);
    }

    /** 탐방 시간: 슬롯 체류 합 + 방문 간 이동 합(null 제외). 출발·귀가 구간과 휴식은 넣지 않는다. */
    int tourMinutesOf(TimelineDto timeline) {
        int total = 0;
        for (TimelineSlotDto slot : timeline.slots()) {
            total += slot.stayMin();
            if (slot.travelToNextMin() != null) {
                total += slot.travelToNextMin();
            }
        }
        return total;
    }

    boolean meetsTourLimit(TimelineDto timeline, int maxTourMin) {
        return tourMinutesOf(timeline) <= maxTourMin;
    }

    /** FOOD 슬롯 하나라도 [windowStart, windowEnd) 와 1분 이상 겹치면 true. 경계에 닿기만 하면 false. */
    boolean coversMeal(TimelineDto timeline, OffsetDateTime windowStart, OffsetDateTime windowEnd) {
        return timeline.slots().stream()
                .filter(slot -> slot.category() == PlaceCategory.FOOD)
                .anyMatch(slot -> overlapsWindow(slot, windowStart, windowEnd));
    }

    /** 체류 구간 [arrival, departure] 와 창 [windowStart, windowEnd) 가 겹치면 true(경계 접촉은 제외). */
    static boolean overlapsWindow(TimelineSlotDto slot, OffsetDateTime windowStart, OffsetDateTime windowEnd) {
        return slot.arrival().isBefore(windowEnd) && slot.departure().isAfter(windowStart);
    }
}
