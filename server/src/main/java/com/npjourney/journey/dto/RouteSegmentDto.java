package com.npjourney.journey.dto;

/** 이동 구간. fromSeqNo 0 은 출발지다. 귀가 구간은 넣지 않는다(timing 으로 표현). */
public record RouteSegmentDto(int fromSeqNo, int toSeqNo, Integer durationMin, boolean estimated) {
}
