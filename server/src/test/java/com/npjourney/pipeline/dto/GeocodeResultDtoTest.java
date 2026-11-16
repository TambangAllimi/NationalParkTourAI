package com.npjourney.pipeline.dto;

import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

@DisplayName("GeocodeResultDto 필수·허용 필드")
class GeocodeResultDtoTest {

	static Stream<Arguments> requiredFieldNull() {
		return Stream.of(
				Arguments.of("lat", (Executable) () -> new GeocodeResultDto(null, 127.0, "주소")),
				Arguments.of("lng", (Executable) () -> new GeocodeResultDto(35.0, null, "주소")));
	}

	@ParameterizedTest(name = "AC-B1: {0} 이 null 이면 NullPointerException")
	@MethodSource("requiredFieldNull")
	void requiredFieldNullIsRejected(String field, Executable construct) {
		assertThatThrownBy(construct::execute).isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-B1: matchedAddress 는 null 이어도 생성된다")
	void matchedAddressMayBeNull() {
		assertThatCode(() -> new GeocodeResultDto(35.0, 127.0, null)).doesNotThrowAnyException();
	}
}
