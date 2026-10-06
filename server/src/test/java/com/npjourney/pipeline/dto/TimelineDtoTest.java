package com.npjourney.pipeline.dto;

import static com.npjourney.pipeline.support.DtoFixtures.END;
import static com.npjourney.pipeline.support.DtoFixtures.START;
import static com.npjourney.pipeline.support.DtoFixtures.slot;
import static com.npjourney.pipeline.support.DtoFixtures.timeline;
import static com.npjourney.pipeline.support.ImmutabilityAssertions.assertUnmodifiable;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.function.Executable;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

@DisplayName("TimelineDto 불변성·필수값")
class TimelineDtoTest {

	@Test
	@DisplayName("AC-A1: 생성 후 원본 slots 에 add 해도 DTO 는 그대로다")
	void slotsAreDefensivelyCopiedOnAdd() {
		List<TimelineSlotDto> source = new ArrayList<>(List.of(slot(1)));
		TimelineDto dto = timeline(source);

		source.add(slot(2));

		assertThat(dto.slots()).hasSize(1);
	}

	@Test
	@DisplayName("AC-A1: 생성 후 원본 slots 를 clear 해도 DTO 는 그대로다")
	void slotsAreDefensivelyCopiedOnClear() {
		List<TimelineSlotDto> source = new ArrayList<>(List.of(slot(1)));
		TimelineDto dto = timeline(source);

		source.clear();

		assertThat(dto.slots()).hasSize(1);
	}

	@Test
	@DisplayName("AC-A2: slots 접근자 목록은 수정할 수 없다")
	void slotsAccessorIsUnmodifiable() {
		TimelineDto dto = timeline(new ArrayList<>(List.of(slot(1))));

		assertUnmodifiable(dto.slots());
	}

	@Test
	@DisplayName("AC-A4: slots 원소가 null 이면 NullPointerException")
	void nullSlotElementIsRejected() {
		List<TimelineSlotDto> withNull = new ArrayList<>(Arrays.asList((TimelineSlotDto) null));

		assertThatThrownBy(() -> timeline(withNull)).isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-A5: 빈 slots 는 허용되고 불변 빈 목록을 돌려준다")
	void emptySlotsAreAllowedAndUnmodifiable() {
		TimelineDto dto = timeline(new ArrayList<>());

		assertThat(dto.slots()).isEmpty();
		assertUnmodifiable(dto.slots());
	}

	static Stream<Arguments> requiredFieldNull() {
		return Stream.of(
				Arguments.of("departure", (Executable) () ->
						new TimelineDto(null, null, false, List.of(), null, false, END)),
				Arguments.of("slots", (Executable) () ->
						new TimelineDto(START, null, false, null, null, false, END)),
				Arguments.of("returnArrival", (Executable) () ->
						new TimelineDto(START, null, false, List.of(), null, false, null)));
	}

	@ParameterizedTest(name = "AC-B1: {0} 이 null 이면 NullPointerException")
	@MethodSource("requiredFieldNull")
	void requiredFieldNullIsRejected(String field, Executable construct) {
		assertThatThrownBy(construct::execute).isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-B2: originTravelMin/returnTravelMin 이 null 이어도 생성된다")
	void optionalTravelMinutesMayBeNull() {
		assertThatCode(() -> new TimelineDto(START, null, false, List.of(), null, false, END))
				.doesNotThrowAnyException();
	}
}
