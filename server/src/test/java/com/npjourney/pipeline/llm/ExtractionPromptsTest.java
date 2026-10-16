package com.npjourney.pipeline.llm;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.DbValueEnum;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import java.util.Arrays;
import java.util.EnumSet;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 프롬프트 문구 고정(AC-EX-A8 문구, AC-EX-D7 설명 누락). 문구를 바꾸면 이 테스트와 Handoff 2.5 를 함께 갱신한다. */
@DisplayName("ExtractionPrompts 문구 (Handoff 2.5)")
class ExtractionPromptsTest {

	private static final String SAMPLE_TEXT_MARKER = "70대 부모님 모시고";

	@Test
	@DisplayName("AC-EX-A8 8필드 요청 system 프롬프트는 Handoff 2.5 전체 예시와 문자열이 같다")
	void conditionPromptMatchesHandoffText() {
		String prompt = ExtractionPrompts.conditionSystemPrompt(EnumSet.allOf(ConditionField.class));

		assertThat(prompt).isEqualTo(LlmFixtures.CONDITION_SYSTEM_PROMPT_TEXT);
	}

	@Test
	@DisplayName("AC-EX-A8 머리말 6줄과 8개 필드 줄이 ConditionField 순서로 들어 있다")
	void conditionPromptHasHeaderAndFieldLinesInOrder() {
		List<String> lines = ExtractionPrompts.conditionSystemPrompt(EnumSet.allOf(ConditionField.class))
				.lines().toList();

		assertThat(lines.subList(0, LlmFixtures.CONDITION_HEADER_LINES.size()))
				.containsExactlyElementsOf(LlmFixtures.CONDITION_HEADER_LINES);
		List<String> fieldKeys = lines.stream().filter(line -> line.startsWith("- "))
				.map(line -> line.substring(2, line.indexOf(':'))).toList();
		assertThat(fieldKeys).containsExactlyElementsOf(
				Arrays.stream(ConditionField.values()).map(ConditionField::jsonKey).toList());
	}

	@Test
	@DisplayName("AC-EX-A8 5개 enum 의 모든 dbValue 와 동반자 어휘 5개를 포함하고 사용자 텍스트는 없다")
	void conditionPromptContainsAllAllowedValues() {
		String prompt = ExtractionPrompts.conditionSystemPrompt(EnumSet.allOf(ConditionField.class));

		Stream.of(ParkName.values(), DurationType.values(), TransportType.values(), WalkLevel.values(),
				RestLevel.values()).flatMap(Arrays::stream).map(DbValueEnum::dbValue)
				.forEach(value -> assertThat(prompt).contains(value));
		assertThat(ExtractionPrompts.COMPANION_VOCABULARY)
				.containsExactly("혼자", "친구연인", "부모님", "단체", "유아가족");
		assertThat(prompt).contains(String.join(", ", ExtractionPrompts.COMPANION_VOCABULARY));
		assertThat(prompt).doesNotContain(SAMPLE_TEXT_MARKER);
	}

	@Test
	@DisplayName("AC-EX-B5 요청 필드가 하나면 필드 줄도 그 하나뿐이다(문구 생성 규칙)")
	void conditionPromptListsOnlyRequestedFields() {
		String prompt = ExtractionPrompts.conditionSystemPrompt(EnumSet.of(ConditionField.REST_LEVEL));

		assertThat(prompt.lines().filter(line -> line.startsWith("- ")).toList())
				.containsExactly(LlmFixtures.CONDITION_FIELD_LINES.get(7));
	}

	@Test
	@DisplayName("AC-EX-D7 REPLAN_SYSTEM_PROMPT 는 Handoff 2.5 텍스트와 같고 6개 상수 이름을 모두 포함한다")
	void replanPromptMatchesHandoffText() {
		assertThat(ExtractionPrompts.REPLAN_SYSTEM_PROMPT).isEqualTo(LlmFixtures.REPLAN_SYSTEM_PROMPT_TEXT);
		for (ReplanReason reason : ReplanReason.values()) {
			assertThat(ExtractionPrompts.REPLAN_SYSTEM_PROMPT).contains("- " + reason.name() + ": ");
		}
	}

	@Test
	@DisplayName("AC-EX-D7 모든 ReplanReason 에 비어 있지 않은 설명이 있다(누락 시 실패)")
	void everyReplanReasonHasDescription() {
		assertThat(ExtractionPrompts.REPLAN_REASON_DESCRIPTIONS.keySet())
				.containsExactlyInAnyOrder(ReplanReason.values());
		assertThat(ExtractionPrompts.REPLAN_REASON_DESCRIPTIONS.values()).allSatisfy(
				description -> assertThat(description).isNotBlank());
	}
}
