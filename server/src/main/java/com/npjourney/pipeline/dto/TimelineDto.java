package com.npjourney.pipeline.dto;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Objects;

/** Journey Engine 이 만든 하루 타임라인. 귀가 구간은 returnTravelMin 에 담는다. */
public record TimelineDto(
        OffsetDateTime departure,
        Integer originTravelMin,
        boolean originTravelEstimated,
        List<TimelineSlotDto> slots,
        Integer returnTravelMin,
        boolean returnTravelEstimated,
        OffsetDateTime returnArrival) {

    public TimelineDto {
        Objects.requireNonNull(departure, "departure");
        slots = List.copyOf(Objects.requireNonNull(slots, "slots"));
        Objects.requireNonNull(returnArrival, "returnArrival");
    }
}
