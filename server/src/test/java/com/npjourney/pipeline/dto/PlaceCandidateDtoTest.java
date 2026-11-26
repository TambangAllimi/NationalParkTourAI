package com.npjourney.pipeline.dto;

import static com.npjourney.pipeline.support.DtoFixtures.ORIGIN;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import java.util.Arrays;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

@DisplayName("PlaceCandidateDto 필수·허용 필드")
class PlaceCandidateDtoTest {

	static Stream<Arguments> requiredFieldNull() {
		return Stream.of(
				Arguments.of("placeType", (Executable) () -> new PlaceCandidateDto(
						null, 1L, "이름", PlaceCategory.FOOD, ORIGIN, null, null, null, null, null, null, 0.5)),
				Arguments.of("placeRefId", (Executable) () -> new PlaceCandidateDto(
						PlaceType.LOCAL_POI, null, "이름", PlaceCategory.FOOD, ORIGIN, null, null, null, null, null, null, 0.5)),
				Arguments.of("name", (Executable) () -> new PlaceCandidateDto(
						PlaceType.LOCAL_POI, 1L, null, PlaceCategory.FOOD, ORIGIN, null, null, null, null, null, null, 0.5)),
				Arguments.of("category", (Executable) () -> new PlaceCandidateDto(
						PlaceType.LOCAL_POI, 1L, "이름", null, ORIGIN, null, null, null, null, null, null, 0.5)),
				Arguments.of("point", (Executable) () -> new PlaceCandidateDto(
						PlaceType.LOCAL_POI, 1L, "이름", PlaceCategory.FOOD, null, null, null, null, null, null, null, 0.5)));
	}

	@ParameterizedTest(name = "AC-B1: {0} 이 null 이면 NullPointerException")
	@MethodSource("requiredFieldNull")
	void requiredFieldNullIsRejected(String field, Executable construct) {
		assertThatThrownBy(construct::execute).isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-V2: score 구성요소가 double 타입으로 있다")
	void hasPrimitiveDoubleScoreComponent() {
		boolean found = Arrays.stream(PlaceCandidateDto.class.getRecordComponents())
				.anyMatch(component -> component.getName().equals("score") && component.getType() == double.class);

		assertThat(found).isTrue();
	}

	@Test
	@DisplayName("AC-B2: source/sourceUrl/stayMin/difficulty/durationMin/tags 가 null 이어도 생성된다")
	void optionalFieldsMayBeNull() {
		assertThatCode(() -> new PlaceCandidateDto(
				PlaceType.LOCAL_POI, 1L, "이름", PlaceCategory.FOOD, ORIGIN,
				null, null, null, null, null, null, 0.5))
				.doesNotThrowAnyException();
	}
}
