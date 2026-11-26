package com.npjourney.pipeline.dto;

/** 한 구간의 이동 결과. estimated=true 이면 지도 API 값이 아니라 좌표 근사치(Haversine)다. */
public record RouteResultDto(int durationMin, int distanceM, boolean estimated) {
}
