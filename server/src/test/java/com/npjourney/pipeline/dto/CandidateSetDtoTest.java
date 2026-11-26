package com.npjourney.pipeline.dto;

import static com.npjourney.pipeline.support.DtoFixtures.candidate;
import static com.npjourney.pipeline.support.ImmutabilityAssertions.assertUnmodifiable;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.enums.RelaxationStage;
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

@DisplayName("CandidateSetDto 불변성·필수값·기본값")
class CandidateSetDtoTest {

	private static CandidateSetDto setOf(List<PlaceCandidateDto> candidates, List<Long> themeIds) {
		return new CandidateSetDto(candidates, RelaxationStage.ALL_CONDITIONS, themeIds);
	}

	@Test
	@DisplayName("AC-A1: 생성 후 원본 candidates 에 add 해도 DTO 는 그대로다")
	void candidatesAreDefensivelyCopiedOnAdd() {
		List<PlaceCandidateDto> source = new ArrayList<>(List.of(candidate(1)));
		CandidateSetDto dto = setOf(source, List.of());

		source.add(candidate(2));

		assertThat(dto.candidates()).hasSize(1);
	}

	@Test
	@DisplayName("AC-A1: 생성 후 원본 candidates 를 clear 해도 DTO 는 그대로다")
	void candidatesAreDefensivelyCopiedOnClear() {
		List<PlaceCandidateDto> source = new ArrayList<>(List.of(candidate(1)));
		CandidateSetDto dto = setOf(source, List.of());

		source.clear();

		assertThat(dto.candidates()).hasSize(1);
	}

	@Test
	@DisplayName("AC-A1: 생성 후 원본 fallbackThemeIds 를 바꿔도 DTO 는 그대로다")
	void fallbackThemeIdsAreDefensivelyCopied() {
		List<Long> source = new ArrayList<>(List.of(10L));
		CandidateSetDto dto = setOf(List.of(), source);

		source.add(20L);
		source.clear();

		assertThat(dto.fallbackThemeIds()).containsExactly(10L);
	}

	@Test
	@DisplayName("AC-A2: candidates 접근자 목록은 수정할 수 없다")
	void candidatesAccessorIsUnmodifiable() {
		CandidateSetDto dto = setOf(new ArrayList<>(List.of(candidate(1))), List.of());

		assertUnmodifiable(dto.candidates());
	}

	@Test
	@DisplayName("AC-A2: fallbackThemeIds 접근자 목록은 수정할 수 없다")
	void fallbackThemeIdsAccessorIsUnmodifiable() {
		CandidateSetDto dto = setOf(List.of(), new ArrayList<>(List.of(10L)));

		assertUnmodifiable(dto.fallbackThemeIds());
	}

	@Test
	@DisplayName("AC-A4: candidates 원소가 null 이면 NullPointerException")
	void nullCandidateElementIsRejected() {
		List<PlaceCandidateDto> withNull = new ArrayList<>(Arrays.asList((PlaceCandidateDto) null));

		assertThatThrownBy(() -> setOf(withNull, List.of())).isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-A4: fallbackThemeIds 원소가 null 이면 NullPointerException")
	void nullThemeIdElementIsRejected() {
		List<Long> withNull = new ArrayList<>(Arrays.asList((Long) null));

		assertThatThrownBy(() -> setOf(List.of(), withNull)).isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-A5: 빈 candidates 는 허용되고 불변 빈 목록을 돌려준다")
	void emptyCandidatesAreAllowedAndUnmodifiable() {
		CandidateSetDto dto = setOf(new ArrayList<>(), List.of());

		assertThat(dto.candidates()).isEmpty();
		assertUnmodifiable(dto.candidates());
	}

	static Stream<Arguments> requiredFieldNull() {
		return Stream.of(
				Arguments.of("candidates", (Executable) () ->
						new CandidateSetDto(null, RelaxationStage.ALL_CONDITIONS, List.of())),
				Arguments.of("stage", (Executable) () ->
						new CandidateSetDto(List.of(), null, List.of())));
	}

	@ParameterizedTest(name = "AC-B1: {0} 이 null 이면 NullPointerException")
	@MethodSource("requiredFieldNull")
	void requiredFieldNullIsRejected(String field, Executable construct) {
		assertThatThrownBy(construct::execute).isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-C3: fallbackThemeIds 가 null 이면 빈 목록이 된다")
	void nullFallbackThemeIdsBecomeEmptyList() {
		CandidateSetDto dto = setOf(List.of(), null);

		assertThat(dto.fallbackThemeIds()).isNotNull().isEmpty();
	}

	@Test
	@DisplayName("AC-C3: 기본값으로 채워진 fallbackThemeIds 도 수정할 수 없다")
	void defaultedFallbackThemeIdsAreUnmodifiable() {
		CandidateSetDto dto = setOf(List.of(), null);

		assertUnmodifiable(dto.fallbackThemeIds());
	}
}
