package com.npjourney.journey.dto;

import com.npjourney.common.dto.GeoPointDto;

/** 출발지(이름 + 좌표). */
public record JourneyEndpointDto(String name, GeoPointDto point) {
}
