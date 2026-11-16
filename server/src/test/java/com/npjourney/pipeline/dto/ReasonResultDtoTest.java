package com.npjourney.pipeline.dto;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("ReasonResultDto 필수 필드")
class ReasonResultDtoTest {

	@Test
	@DisplayName("AC-B1: reason 이 null 이면 NullPointerException")
	void nullReasonIsRejected() {
		assertThatThrownBy(() -> new ReasonResultDto(1, null)).isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-B1: reason 이 있으면 정상 생성된다")
	void validReasonIsAccepted() {
		assertThatCode(() -> new ReasonResultDto(1, "추천 이유")).doesNotThrowAnyException();
	}
}
