package com.npjourney.journey.dto;

import java.time.OffsetDateTime;

/** 출발·귀가 시각과 출발지·귀가 이동 시간. returnArrivalTime 은 저장하지 않고 계산한다. */
public record JourneyTimingDto(
        OffsetDateTime departureTime,
        Integer originTravelMin,
        boolean originTravelEstimated,
        Integer returnTravelMin,
        boolean returnTravelEstimated,
        OffsetDateTime returnArrivalTime) {
}
