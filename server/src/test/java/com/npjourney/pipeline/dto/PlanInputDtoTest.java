package com.npjourney.pipeline.dto;

import static com.npjourney.pipeline.support.DtoFixtures.END;
import static com.npjourney.pipeline.support.DtoFixtures.ORIGIN;
import static com.npjourney.pipeline.support.DtoFixtures.START;
import static com.npjourney.pipeline.support.DtoFixtures.candidate;
import static com.npjourney.pipeline.support.DtoFixtures.planInput;
import static com.npjourney.pipeline.support.DtoFixtures.slot;
import static com.npjourney.pipeline.support.ImmutabilityAssertions.assertUnmodifiable;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import java.lang.reflect.RecordComponent;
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

@DisplayName("PlanInputDto 불변성·필수값·기본값")
class PlanInputDtoTest {

	private static final GeoPointDto RETURN_POINT = new GeoPointDto(36.0, 128.0);

	@Test
	@DisplayName("AC-V2: 구성요소는 정확히 11개이고 groupMeta 가 없다")
	void hasExactlyElevenComponentsWithoutGroupMeta() {
		List<String> names = Arrays.stream(PlanInputDto.class.getRecordComponents())
				.map(RecordComponent::getName)
				.toList();

		assertThat(names).containsExactly(
				"candidates", "origin", "startTime", "endTime", "returnPoint", "restMin",
				"transport", "walkLevel", "staminaLevel", "companion", "lockedItems");
	}

	@Test
	@DisplayName("AC-A1: 생성 후 원본 candidates 에 add 해도 DTO 는 그대로다")
	void candidatesAreDefensivelyCopiedOnAdd() {
		List<PlaceCandidateDto> source = new ArrayList<>(List.of(candidate(1)));
		PlanInputDto dto = planInput(source, null, List.of());

		source.add(candidate(2));

		assertThat(dto.candidates()).hasSize(1);
	}

	@Test
	@DisplayName("AC-A1: 생성 후 원본 candidates 를 clear 해도 DTO 는 그대로다")
	void candidatesAreDefensivelyCopiedOnClear() {
		List<PlaceCandidateDto> source = new ArrayList<>(List.of(candidate(1)));
		PlanInputDto dto = planInput(source, null, List.of());

		source.clear();

		assertThat(dto.candidates()).hasSize(1);
	}

	@Test
	@DisplayName("AC-A1: 생성 후 원본 lockedItems 를 바꿔도 DTO 는 그대로다")
	void lockedItemsAreDefensivelyCopied() {
		List<TimelineSlotDto> source = new ArrayList<>(List.of(slot(1)));
		PlanInputDto dto = planInput(List.of(), null, source);

		source.add(slot(2));
		source.clear();

		assertThat(dto.lockedItems()).hasSize(1);
	}

	@Test
	@DisplayName("AC-A2: candidates 접근자 목록은 수정할 수 없다")
	void candidatesAccessorIsUnmodifiable() {
		PlanInputDto dto = planInput(new ArrayList<>(List.of(candidate(1))), null, List.of());

		assertUnmodifiable(dto.candidates());
	}

	@Test
	@DisplayName("AC-A2: lockedItems 접근자 목록은 수정할 수 없다")
	void lockedItemsAccessorIsUnmodifiable() {
		PlanInputDto dto = planInput(List.of(), null, new ArrayList<>(List.of(slot(1))));

		assertUnmodifiable(dto.lockedItems());
	}

	@Test
	@DisplayName("AC-A4: candidates 원소가 null 이면 NullPointerException")
	void nullCandidateElementIsRejected() {
		List<PlaceCandidateDto> withNull = new ArrayList<>(Arrays.asList((PlaceCandidateDto) null));

		assertThatThrownBy(() -> planInput(withNull, null, List.of())).isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-A4: lockedItems 원소가 null 이면 NullPointerException")
	void nullLockedItemElementIsRejected() {
		List<TimelineSlotDto> withNull = new ArrayList<>(Arrays.asList((TimelineSlotDto) null));

		assertThatThrownBy(() -> planInput(List.of(), null, withNull)).isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-A5: 빈 candidates 는 허용되고 불변 빈 목록을 돌려준다")
	void emptyCandidatesAreAllowedAndUnmodifiable() {
		PlanInputDto dto = planInput(new ArrayList<>(), null, List.of());

		assertThat(dto.candidates()).isEmpty();
		assertUnmodifiable(dto.candidates());
	}

	static Stream<Arguments> requiredFieldNull() {
		List<PlaceCandidateDto> c = List.of();
		return Stream.of(
				Arguments.of("candidates", (Executable) () -> new PlanInputDto(
						null, ORIGIN, START, END, null, null, TransportType.PRIVATE_CAR, WalkLevel.NORMAL, null, null, null)),
				Arguments.of("origin", (Executable) () -> new PlanInputDto(
						c, null, START, END, null, null, TransportType.PRIVATE_CAR, WalkLevel.NORMAL, null, null, null)),
				Arguments.of("startTime", (Executable) () -> new PlanInputDto(
						c, ORIGIN, null, END, null, null, TransportType.PRIVATE_CAR, WalkLevel.NORMAL, null, null, null)),
				Arguments.of("endTime", (Executable) () -> new PlanInputDto(
						c, ORIGIN, START, null, null, null, TransportType.PRIVATE_CAR, WalkLevel.NORMAL, null, null, null)),
				Arguments.of("transport", (Executable) () -> new PlanInputDto(
						c, ORIGIN, START, END, null, null, null, WalkLevel.NORMAL, null, null, null)),
				Arguments.of("walkLevel", (Executable) () -> new PlanInputDto(
						c, ORIGIN, START, END, null, null, TransportType.PRIVATE_CAR, null, null, null, null)));
	}

	@ParameterizedTest(name = "AC-B1: {0} 이 null 이면 NullPointerException")
	@MethodSource("requiredFieldNull")
	void requiredFieldNullIsRejected(String field, Executable construct) {
		assertThatThrownBy(construct::execute).isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-B2: restMin/staminaLevel/companion/returnPoint/lockedItems 가 null 이어도 생성된다")
	void optionalFieldsMayBeNull() {
		assertThatCode(() -> new PlanInputDto(
				List.of(), ORIGIN, START, END, null, null,
				TransportType.PRIVATE_CAR, WalkLevel.NORMAL, null, null, null))
				.doesNotThrowAnyException();
	}

	@Test
	@DisplayName("AC-B3: endTime 이 startTime 보다 빨라도 DTO 단계에서는 예외가 없다")
	void endBeforeStartIsNotValidatedByDto() {
		assertThatCode(() -> new PlanInputDto(
				List.of(), ORIGIN, END, START, null, null,
				TransportType.PRIVATE_CAR, WalkLevel.NORMAL, null, null, List.of()))
				.doesNotThrowAnyException();
	}

	@Test
	@DisplayName("AC-B3: endTime 이 startTime 과 같아도 DTO 단계에서는 예외가 없다")
	void endEqualToStartIsNotValidatedByDto() {
		assertThatCode(() -> new PlanInputDto(
				List.of(), ORIGIN, START, START, null, null,
				TransportType.PRIVATE_CAR, WalkLevel.NORMAL, null, null, List.of()))
				.doesNotThrowAnyException();
	}

	@Test
	@DisplayName("AC-C1: returnPoint 가 null 이면 origin 과 같다")
	void nullReturnPointDefaultsToOrigin() {
		PlanInputDto dto = planInput(List.of(), null, List.of());

		assertThat(dto.returnPoint()).isEqualTo(ORIGIN);
	}

	@Test
	@DisplayName("AC-C1: returnPoint 값을 주면 그 값이 유지된다")
	void givenReturnPointIsKept() {
		PlanInputDto dto = planInput(List.of(), RETURN_POINT, List.of());

		assertThat(dto.returnPoint()).isEqualTo(RETURN_POINT);
	}

	@Test
	@DisplayName("AC-C2: lockedItems 가 null 이면 빈 목록이 된다")
	void nullLockedItemsBecomeEmptyList() {
		PlanInputDto dto = planInput(List.of(), null, null);

		assertThat(dto.lockedItems()).isNotNull().isEmpty();
	}

	@Test
	@DisplayName("AC-C2: 기본값으로 채워진 lockedItems 도 수정할 수 없다")
	void defaultedLockedItemsAreUnmodifiable() {
		PlanInputDto dto = planInput(List.of(), null, null);

		assertUnmodifiable(dto.lockedItems());
	}
}
