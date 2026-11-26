package com.npjourney.pipeline.dto;

import java.util.Objects;

/**
 * 날씨 예보. 잠정 최소 정의이며 ④ 가 기상청 응답 필드를 확정하면 함께 교체한다.
 * condition 은 필수, temperatureCelsius 는 null 허용.
 */
public record WeatherForecastDto(WeatherCondition condition, Integer temperatureCelsius) {

    public WeatherForecastDto {
        Objects.requireNonNull(condition, "condition");
    }

    /** 기능정의서 M-1 날씨 상태 4종(맑음·흐림·비·눈). */
    public enum WeatherCondition {
        CLEAR,
        CLOUDY,
        RAIN,
        SNOW
    }
}
