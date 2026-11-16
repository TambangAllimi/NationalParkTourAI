package com.npjourney.pipeline.dto;

import static com.npjourney.pipeline.support.DtoFixtures.ORIGIN;
import static com.npjourney.pipeline.support.DtoFixtures.START;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

@DisplayName("TimelineSlotDto 필수·허용 필드")
class TimelineSlotDtoTest {

	static Stream<Arguments> requiredFieldNull() {
		return Stream.of(
				Arguments.of("placeType", (Executable) () -> new TimelineSlotDto(
						1, null, 1L, "이름", PlaceCategory.FOOD, ORIGIN, START, START, 30, null, false, null, null)),
				Arguments.of("placeRefId", (Executable) () -> new TimelineSlotDto(
						1, PlaceType.LOCAL_POI, null, "이름", PlaceCategory.FOOD, ORIGIN, START, START, 30, null, false, null, null)),
				Arguments.of("placeName", (Executable) () -> new TimelineSlotDto(
						1, PlaceType.LOCAL_POI, 1L, null, PlaceCategory.FOOD, ORIGIN, START, START, 30, null, false, null, null)),
				Arguments.of("category", (Executable) () -> new TimelineSlotDto(
						1, PlaceType.LOCAL_POI, 1L, "이름", null, ORIGIN, START, START, 30, null, false, null, null)),
				Arguments.of("point", (Executable) () -> new TimelineSlotDto(
						1, PlaceType.LOCAL_POI, 1L, "이름", PlaceCategory.FOOD, null, START, START, 30, null, false, null, null)),
				Arguments.of("arrival", (Executable) () -> new TimelineSlotDto(
						1, PlaceType.LOCAL_POI, 1L, "이름", PlaceCategory.FOOD, ORIGIN, null, START, 30, null, false, null, null)),
				Arguments.of("departure", (Executable) () -> new TimelineSlotDto(
						1, PlaceType.LOCAL_POI, 1L, "이름", PlaceCategory.FOOD, ORIGIN, START, null, 30, null, false, null, null)));
	}

	@ParameterizedTest(name = "AC-B1: {0} 이 null 이면 NullPointerException")
	@MethodSource("requiredFieldNull")
	void requiredFieldNullIsRejected(String field, Executable construct) {
		assertThatThrownBy(construct::execute).isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-B2: travelToNextMin/source/sourceUrl 이 null 이어도 생성된다")
	void optionalFieldsMayBeNull() {
		assertThatCode(() -> new TimelineSlotDto(
				1, PlaceType.LOCAL_POI, 1L, "이름", PlaceCategory.FOOD, ORIGIN, START, START, 30,
				null, false, null, null))
				.doesNotThrowAnyException();
	}
}
