package com.npjourney.journey.dto;

/** JRN-06 진행 화면 응답. 4개 키는 항상 존재하고 값이 없으면 null 이다. */
public record JourneyLiveResponseDto(
        JourneyResponseDto journey,
        JourneyItemResponseDto currentItem,
        JourneyItemResponseDto nextItem,
        JourneyWeatherDto weather) {
}
