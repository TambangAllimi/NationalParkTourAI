package com.npjourney.journey.dto;

/**
 * JRN-06 날씨. condition 은 파이프라인의 날씨 enum 과 이름으로 대응하는 별도 enum 이다
 * (journey/dto 는 pipeline 타입을 import 하지 않는다).
 */
public record JourneyWeatherDto(WeatherCondition condition, Integer temperatureCelsius) {

    /** 날씨 상태 4종(맑음·흐림·비·눈). */
    public enum WeatherCondition {
        CLEAR,
        CLOUDY,
        RAIN,
        SNOW
    }
}
