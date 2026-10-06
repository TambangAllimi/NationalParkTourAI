package com.npjourney.pipeline.dto;

/** 주소 → 좌표 변환 결과. lat, lng 는 필수, matchedAddress 는 null 허용. */
public record GeocodeResultDto(Double lat, Double lng, String matchedAddress) {
}
