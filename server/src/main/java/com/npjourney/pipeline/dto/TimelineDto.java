package com.npjourney.pipeline.dto;

import java.time.OffsetDateTime;
import java.util.List;

/** Journey Engine 이 만든 하루 타임라인. 귀가 구간은 returnTravelMin 에 담는다. */
public record TimelineDto(
        OffsetDateTime departure,
        Integer originTravelMin,
        boolean originTravelEstimated,
        List<TimelineSlotDto> slots,
        Integer returnTravelMin,
        boolean returnTravelEstimated,
        OffsetDateTime returnArrival) {
}
