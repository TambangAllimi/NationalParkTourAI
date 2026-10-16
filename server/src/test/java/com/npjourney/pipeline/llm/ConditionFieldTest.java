package com.npjourney.pipeline.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.enums.RestLevel;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** 요청 필드 계산(AC-EX-B5 단위, 기입력 판단 B3). Spring 없음. */
@DisplayName("ConditionField 요청 필드 계산")
class ConditionFieldTest {

	private static final ExtractedConditionDto ALL_BUT_REST_LEVEL = new ExtractedConditionDto(
			LlmFixtures.FULL_DTO.region(), LlmFixtures.FULL_DTO.companion(), LlmFixtures.FULL_DTO.durationType(),
			LlmFixtures.FULL_DTO.transport(), LlmFixtures.FULL_DTO.maxWalkLevel(), LlmFixtures.FULL_DTO.foodPref(),
			LlmFixtures.FULL_DTO.travelStyle(), null);

	@Test
	@DisplayName("jsonKey 는 Handoff 2.3 의 snake_case 키이고 선언 순서는 DTO 컴포넌트 순서다")
	void jsonKeysInDeclarationOrder() {
		assertThat(ConditionField.values()).extracting(ConditionField::jsonKey).containsExactly("region",
				"companion", "duration_type", "transport", "max_walk_level", "food_pref", "travel_style",
				"rest_level");
	}

	@Test
	@DisplayName("AC-EX-B5 null 기입력이면 8필드 전부를 선언 순서로 돌려준다")
	void nullMeansAllFields() {
		assertThat(ConditionField.requestedFor(null)).containsExactly(ConditionField.values());
	}

	@Test
	@DisplayName("AC-EX-B5 empty() 기입력도 8필드 전부다")
	void emptyMeansAllFields() {
		assertThat(ConditionField.requestedFor(ExtractedConditionDto.empty()))
				.containsExactly(ConditionField.values());
	}

	@Test
	@DisplayName("AC-EX-B5 7필드 기입력이면 rest_level 하나만 요청한다")
	void onlyMissingFieldRequested() {
		assertThat(ConditionField.requestedFor(ALL_BUT_REST_LEVEL)).containsExactly(ConditionField.REST_LEVEL);
	}

	@Test
	@DisplayName("AC-EX-B2 8필드 모두 기입력이면 빈 집합이다")
	void allFilledMeansNothingRequested() {
		assertThat(ConditionField.requestedFor(LlmFixtures.FULL_DTO)).isEmpty();
	}

	@Test
	@DisplayName("AC-EX-B5 돌려준 집합은 불변이다(add → UnsupportedOperationException)")
	void requestedSetIsImmutable() {
		Set<ConditionField> requested = ConditionField.requestedFor(ALL_BUT_REST_LEVEL);

		assertThatThrownBy(() -> requested.add(ConditionField.REGION))
				.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	@DisplayName("AC-EX-B3 공백 문자열 companion·빈 문자열 foodPref 는 미입력으로 본다")
	void blankStringsAreNotFilled() {
		ExtractedConditionDto alreadyInput = new ExtractedConditionDto(LlmFixtures.FULL_DTO.region(), "  ",
				LlmFixtures.FULL_DTO.durationType(), LlmFixtures.FULL_DTO.transport(),
				LlmFixtures.FULL_DTO.maxWalkLevel(), "", LlmFixtures.FULL_DTO.travelStyle(), RestLevel.BASIC);

		assertThat(ConditionField.requestedFor(alreadyInput))
				.containsExactly(ConditionField.COMPANION, ConditionField.FOOD_PREF);
		assertThat(ConditionField.COMPANION.isFilledIn(alreadyInput)).isFalse();
		assertThat(ConditionField.FOOD_PREF.isFilledIn(alreadyInput)).isFalse();
	}

	@ParameterizedTest(name = "AC-EX-B5 {0}: FULL_DTO 에서는 채워짐, empty() 에서는 비어 있음")
	@EnumSource(ConditionField.class)
	void isFilledInPerField(ConditionField field) {
		assertThat(field.isFilledIn(LlmFixtures.FULL_DTO)).isTrue();
		assertThat(field.isFilledIn(ExtractedConditionDto.empty())).isFalse();
	}
}
