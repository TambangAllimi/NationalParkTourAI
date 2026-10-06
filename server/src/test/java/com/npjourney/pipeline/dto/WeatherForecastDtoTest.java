package com.npjourney.pipeline.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.pipeline.dto.WeatherForecastDto.WeatherCondition;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("WeatherForecastDto 필수·허용 필드 (잠정 정의)")
class WeatherForecastDtoTest {

	@Test
	@DisplayName("AC-B1: condition 이 null 이면 NullPointerException")
	void nullConditionIsRejected() {
		assertThatThrownBy(() -> new WeatherForecastDto(null, 20)).isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-B1: temperatureCelsius 는 null 이어도 생성된다")
	void temperatureMayBeNull() {
		assertThatCode(() -> new WeatherForecastDto(WeatherCondition.CLEAR, null)).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("날씨 상태는 맑음·흐림·비·눈 4종이다 (2.3 잠정 정의)")
	void weatherConditionHasFourValues() {
		assertThat(WeatherCondition.values())
				.containsExactly(WeatherCondition.CLEAR, WeatherCondition.CLOUDY, WeatherCondition.RAIN, WeatherCondition.SNOW);
	}
}
