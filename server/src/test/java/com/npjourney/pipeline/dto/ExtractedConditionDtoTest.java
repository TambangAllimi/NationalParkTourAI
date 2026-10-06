package com.npjourney.pipeline.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("ExtractedConditionDto v6 계약")
class ExtractedConditionDtoTest {

	@Test
	@DisplayName("AC-V1: 구성요소는 정확히 8개이고 budget 이 없다")
	void hasExactlyEightComponentsWithoutBudget() {
		List<String> names = Arrays.stream(ExtractedConditionDto.class.getRecordComponents())
				.map(RecordComponent::getName)
				.toList();

		assertThat(names).containsExactly(
				"region", "companion", "durationType", "transport",
				"maxWalkLevel", "foodPref", "travelStyle", "restLevel");
	}

	@Test
	@DisplayName("AC-B2: 8필드 전부 null 로 생성된다")
	void allFieldsMayBeNull() {
		assertThatCode(() -> new ExtractedConditionDto(null, null, null, null, null, null, null, null))
				.doesNotThrowAnyException();
	}

	@Test
	@DisplayName("AC-V3: empty() 는 8필드가 모두 null 이다")
	void emptyHasAllFieldsNull() {
		ExtractedConditionDto empty = ExtractedConditionDto.empty();

		assertThat(empty).isEqualTo(new ExtractedConditionDto(null, null, null, null, null, null, null, null));
	}

	@Test
	@DisplayName("AC-V3: empty() 는 호출할 때마다 같은 값(equals)이다")
	void emptyIsEqualAcrossCalls() {
		assertThat(ExtractedConditionDto.empty()).isEqualTo(ExtractedConditionDto.empty());
	}
}
