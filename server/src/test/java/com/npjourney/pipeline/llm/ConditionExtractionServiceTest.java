package com.npjourney.pipeline.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.npjourney.common.enums.DbValueEnum;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.pipeline.orchestration.LogCapture;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * ConditionExtractionService 단위(AC-EX-A1~A9, B1~B4, C7 서비스 경유, D1~D8, L1). LlmClient 는 mock 이다.
 * 실제 LLM 을 부르지 않는다.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ConditionExtractionService 조건 추출·재계획 해석")
class ConditionExtractionServiceTest {

	private static final List<String> SENSITIVE_VALUES = List.of(LlmFixtures.SAMPLE_TEXT, "부모님", "한식", "사진 위주",
			"내장산");

	static final List<String> MALFORMED_BODIES = LlmFixtures.MALFORMED_BODIES;

	@Mock
	private LlmClient llmClient;

	private ConditionExtractionService service;

	@BeforeEach
	void setUp() {
		service = new ConditionExtractionService(llmClient);
	}

	private void givenConditionResponse(String body) {
		given(llmClient.complete(eq(LlmStep.CONDITION_EXTRACTION), anyString(), anyString())).willReturn(body);
	}

	private void givenReplanResponse(String body) {
		given(llmClient.complete(eq(LlmStep.REPLAN_INTERPRETATION), anyString(), anyString())).willReturn(body);
	}

	/** 마지막 Step A 호출의 [system, user] 프롬프트. */
	private List<String> capturedConditionPrompts(int expectedCalls) {
		ArgumentCaptor<String> system = ArgumentCaptor.forClass(String.class);
		ArgumentCaptor<String> user = ArgumentCaptor.forClass(String.class);
		verify(llmClient, times(expectedCalls)).complete(eq(LlmStep.CONDITION_EXTRACTION), system.capture(),
				user.capture());
		return List.of(system.getValue(), user.getValue());
	}

	private static List<String> fieldLines(String systemPrompt) {
		return systemPrompt.lines().filter(line -> line.startsWith("- ")).toList();
	}

	private static void assertLlmCallFailed(Runnable call) {
		assertThatThrownBy(call::run).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.LLM_CALL_FAILED));
	}

	// ================= A. 조건 추출 정상

	@Test
	@DisplayName("AC-EX-A1 기입력 없음 + FULL_RESPONSE → FULL_DTO, Step A 로 1회 호출하고 user 는 원문")
	void extractsAllEightFields() {
		givenConditionResponse(LlmFixtures.FULL_RESPONSE);

		ExtractedConditionDto result = service.extract(LlmFixtures.SAMPLE_TEXT, null);

		assertThat(result).isEqualTo(LlmFixtures.FULL_DTO);
		verify(llmClient, times(1)).complete(eq(LlmStep.CONDITION_EXTRACTION), anyString(),
				eq(LlmFixtures.SAMPLE_TEXT));
	}

	@Test
	@DisplayName("AC-EX-A2 8키 모두 null 이면 empty()")
	void allNullKeysGiveEmpty() {
		givenConditionResponse(LlmFixtures.objectWith(List.of(ConditionField.values()), "null"));

		assertThat(service.extract(LlmFixtures.SAMPLE_TEXT, null)).isEqualTo(ExtractedConditionDto.empty());
	}

	@Test
	@DisplayName("AC-EX-A3 food_pref·travel_style 만 온 응답은 그 두 필드만 값이 있다")
	void partialResponseFillsOnlyGivenFields() {
		givenConditionResponse("{\"food_pref\":\"해산물\",\"travel_style\":\"사진 위주\"}");

		assertThat(service.extract(LlmFixtures.SAMPLE_TEXT, null))
				.isEqualTo(new ExtractedConditionDto(null, null, null, null, null, "해산물", "사진 위주", null));
	}

	static Stream<Arguments> enumConstants() {
		return Stream.of(
				enumCases(ConditionField.REGION, ParkName.values()),
				enumCases(ConditionField.DURATION_TYPE, DurationType.values()),
				enumCases(ConditionField.TRANSPORT, TransportType.values()),
				enumCases(ConditionField.MAX_WALK_LEVEL, WalkLevel.values()),
				enumCases(ConditionField.REST_LEVEL, RestLevel.values()))
				.flatMap(cases -> cases);
	}

	private static Stream<Arguments> enumCases(ConditionField field, DbValueEnum[] constants) {
		return Arrays.stream(constants).map(constant -> arguments(field, constant.dbValue(), constant));
	}

	@ParameterizedTest(name = "AC-EX-A4 {0} = \"{1}\" → {2}")
	@MethodSource("enumConstants")
	void everyEnumDbValueIsConverted(ConditionField field, String dbValue, DbValueEnum expected) {
		givenConditionResponse("{\"" + field.jsonKey() + "\":" + LlmFixtures.jsonString(dbValue) + "}");

		ExtractedConditionDto result = service.extract(LlmFixtures.SAMPLE_TEXT, null);

		assertThat(LlmFixtures.fieldValue(result, field)).isEqualTo(expected);
	}

	@Test
	@DisplayName("AC-EX-A5 앞뒤 공백·줄바꿈을 다듬어 user 프롬프트로 보낸다")
	void userTextIsStripped() {
		givenConditionResponse("{}");

		service.extract("  내장산 가요 \n", null);

		assertThat(capturedConditionPrompts(1).get(1)).isEqualTo("내장산 가요");
	}

	@Test
	@DisplayName("AC-EX-A5 600자 입력은 앞 500 코드 포인트만 보낸다")
	void longTextIsCutTo500CodePoints() {
		givenConditionResponse("{}");
		String text = "가나다".repeat(200);

		service.extract(text, null);

		assertThat(capturedConditionPrompts(1).get(1)).isEqualTo(text.substring(0, 500));
		assertThat(ConditionExtractionService.MAX_INPUT_CODE_POINTS).isEqualTo(500);
	}

	@Test
	@DisplayName("AC-EX-A5 499자 + 이모지 + 10자 → 이모지를 포함한 500 코드 포인트, 짝 없는 서로게이트 없음")
	void cutDoesNotSplitSurrogatePair() {
		givenConditionResponse("{}");
		String head = "가".repeat(499);

		service.extract(head + "😀" + "나".repeat(10), null);

		String sent = capturedConditionPrompts(1).get(1);
		assertThat(sent).isEqualTo(head + "😀");
		assertThat(sent.codePointCount(0, sent.length())).isEqualTo(500);
		assertThat(sent.codePoints().filter(cp -> cp >= Character.MIN_SURROGATE && cp <= Character.MAX_SURROGATE))
				.as("짝 없는 서로게이트").isEmpty();
	}

	@ParameterizedTest(name = "AC-EX-A6 공백 입력 [{0}] → empty(), LLM 호출 0회")
	@ValueSource(strings = {"", "   ", "\n\t"})
	void blankTextSkipsLlm(String text) {
		assertThat(service.extract(text, null)).isEqualTo(ExtractedConditionDto.empty());
		verifyNoInteractions(llmClient);
	}

	@Test
	@DisplayName("AC-EX-A7 userText null → NullPointerException, LLM 호출 0회")
	void nullTextThrowsNpe() {
		assertThatThrownBy(() -> service.extract(null, null)).isInstanceOf(NullPointerException.class);
		verifyNoInteractions(llmClient);
	}

	@Test
	@DisplayName("AC-EX-A8 기입력 없음이면 system 프롬프트가 Handoff 2.5 전체 예시와 같고 사용자 텍스트가 없다")
	void systemPromptForAllFields() {
		givenConditionResponse(LlmFixtures.FULL_RESPONSE);

		service.extract(LlmFixtures.SAMPLE_TEXT, null);

		String system = capturedConditionPrompts(1).get(0);
		assertThat(system).isEqualTo(LlmFixtures.CONDITION_SYSTEM_PROMPT_TEXT);
		assertThat(system).doesNotContain(LlmFixtures.SAMPLE_TEXT);
		assertThat(fieldLines(system)).containsExactlyElementsOf(LlmFixtures.CONDITION_FIELD_LINES);
	}

	@Test
	@DisplayName("AC-EX-A9 같은 인자로 2회 호출하면 결과와 system 프롬프트가 같다(결정론)")
	void sameInputSameOutput() {
		givenConditionResponse(LlmFixtures.FULL_RESPONSE);

		ExtractedConditionDto first = service.extract(LlmFixtures.SAMPLE_TEXT, null);
		ExtractedConditionDto second = service.extract(LlmFixtures.SAMPLE_TEXT, null);

		ArgumentCaptor<String> system = ArgumentCaptor.forClass(String.class);
		verify(llmClient, times(2)).complete(eq(LlmStep.CONDITION_EXTRACTION), system.capture(), anyString());
		assertThat(first).isEqualTo(second);
		assertThat(system.getAllValues().get(0)).isEqualTo(system.getAllValues().get(1));
	}

	// ================= B. 기입력 보호

	@Test
	@DisplayName("AC-EX-B1 기입력 region·companion 은 프롬프트에서 빠지고, LLM 이 내도 결과는 null")
	void alreadyInputFieldsAreExcluded() {
		String response = LlmFixtures.FULL_RESPONSE.replace("\"내장산\"", "\"덕유산\"").replace("\"부모님\"", "\"단체\"");
		givenConditionResponse(response);
		ExtractedConditionDto alreadyInput = new ExtractedConditionDto(ParkName.NAEJANGSAN, "부모님", null, null, null,
				null, null, null);

		ExtractedConditionDto result = service.extract(LlmFixtures.SAMPLE_TEXT, alreadyInput);

		String system = capturedConditionPrompts(1).get(0);
		assertThat(system).doesNotContain("- region:").doesNotContain("- companion:");
		assertThat(fieldLines(system))
				.containsExactlyElementsOf(LlmFixtures.CONDITION_FIELD_LINES.subList(2, 8));
		assertThat(result).isEqualTo(new ExtractedConditionDto(null, null, DurationType.DAY_TRIP,
				TransportType.PRIVATE_CAR, WalkLevel.EASY, "한식", "사진 위주", RestLevel.OFTEN));
	}

	@Test
	@DisplayName("AC-EX-B2 8필드 모두 기입력이면 empty(), LLM 호출 0회")
	void allFilledSkipsLlm() {
		assertThat(service.extract(LlmFixtures.SAMPLE_TEXT, LlmFixtures.FULL_DTO))
				.isEqualTo(ExtractedConditionDto.empty());
		verifyNoInteractions(llmClient);
	}

	@Test
	@DisplayName("AC-EX-B3 공백 companion·빈 foodPref 는 미입력이라 요청 필드에 들어가고 추출된다")
	void blankStringsAreRequested() {
		givenConditionResponse(LlmFixtures.FULL_RESPONSE);
		ExtractedConditionDto alreadyInput = new ExtractedConditionDto(ParkName.DEOGYUSAN, "  ",
				DurationType.ONE_NIGHT, TransportType.PUBLIC_TRANSPORT, WalkLevel.HARD, "", "경치는 한적",
				RestLevel.BASIC);

		ExtractedConditionDto result = service.extract(LlmFixtures.SAMPLE_TEXT, alreadyInput);

		assertThat(fieldLines(capturedConditionPrompts(1).get(0))).containsExactly(
				LlmFixtures.CONDITION_FIELD_LINES.get(1), LlmFixtures.CONDITION_FIELD_LINES.get(5));
		assertThat(result).isEqualTo(new ExtractedConditionDto(null, "부모님", null, null, null, "한식", null, null));
	}

	@Test
	@DisplayName("AC-EX-B4 alreadyInput null 과 empty() 는 system 프롬프트·결과가 같다")
	void nullAndEmptyAlreadyInputAreSame() {
		givenConditionResponse(LlmFixtures.FULL_RESPONSE);

		ExtractedConditionDto withNull = service.extract(LlmFixtures.SAMPLE_TEXT, null);
		ExtractedConditionDto withEmpty = service.extract(LlmFixtures.SAMPLE_TEXT, ExtractedConditionDto.empty());

		ArgumentCaptor<String> system = ArgumentCaptor.forClass(String.class);
		verify(llmClient, times(2)).complete(eq(LlmStep.CONDITION_EXTRACTION), system.capture(), anyString());
		assertThat(withNull).isEqualTo(withEmpty);
		assertThat(system.getAllValues().get(0)).isEqualTo(system.getAllValues().get(1));
	}

	@Test
	@DisplayName("AC-EX-B5 7필드 기입력이면 system 프롬프트 필드 줄은 rest_level 하나뿐이다")
	void onlyRestLevelRequested() {
		givenConditionResponse("{\"rest_level\":\"자주\",\"region\":\"덕유산\"}");
		ExtractedConditionDto alreadyInput = new ExtractedConditionDto(ParkName.NAEJANGSAN, "부모님",
				DurationType.DAY_TRIP, TransportType.PRIVATE_CAR, WalkLevel.EASY, "한식", "사진 위주", null);

		ExtractedConditionDto result = service.extract(LlmFixtures.SAMPLE_TEXT, alreadyInput);

		assertThat(fieldLines(capturedConditionPrompts(1).get(0)))
				.containsExactly(LlmFixtures.CONDITION_FIELD_LINES.get(7));
		assertThat(result).isEqualTo(new ExtractedConditionDto(null, null, null, null, null, null, null,
				RestLevel.OFTEN));
	}

	// ================= C7 서비스 경유

	@ParameterizedTest(name = "AC-EX-C7 서비스 경유: LLM 본문 [{0}] → LLM_CALL_FAILED")
	@FieldSource("MALFORMED_BODIES")
	void malformedBodyFailsThroughService(String body) {
		givenConditionResponse(body);

		assertLlmCallFailed(() -> service.extract(LlmFixtures.SAMPLE_TEXT, null));
	}

	@Test
	@DisplayName("AC-EX-C7 LlmClient 의 LLM_CALL_FAILED 는 그대로 전파된다")
	void llmFailurePropagates() {
		BusinessException failure = new BusinessException(ErrorCode.LLM_CALL_FAILED);
		given(llmClient.complete(any(), anyString(), anyString())).willThrow(failure);

		assertThatThrownBy(() -> service.extract(LlmFixtures.SAMPLE_TEXT, null)).isSameAs(failure);
	}

	// ================= D. 재계획 사유 해석

	@ParameterizedTest(name = "AC-EX-D1 {0} 하나 → [{0}]")
	@EnumSource(ReplanReason.class)
	void interpretsSingleReason(ReplanReason reason) {
		givenReplanResponse("{\"reasons\":[\"" + reason.name() + "\"]}");

		assertThat(service.interpretReplan(LlmFixtures.REPLAN_TEXT)).containsExactly(reason);
	}

	@Test
	@DisplayName("AC-EX-D2 [ADD_REST, DELAY] 는 그대로, [DELAY, REDUCE_WALK, DELAY] 는 [REDUCE_WALK, DELAY]")
	void multipleReasonsDedupedInDeclarationOrder() {
		given(llmClient.complete(eq(LlmStep.REPLAN_INTERPRETATION), anyString(), anyString()))
				.willReturn("{\"reasons\":[\"ADD_REST\",\"DELAY\"]}", "{\"reasons\":[\"DELAY\",\"REDUCE_WALK\",\"DELAY\"]}");

		assertThat(service.interpretReplan("점심이 늦어져서 30분 밀렸고 좀 쉬고 싶어요"))
				.containsExactly(ReplanReason.ADD_REST, ReplanReason.DELAY);
		assertThat(service.interpretReplan("늦었고 다리가 아파요"))
				.containsExactly(ReplanReason.REDUCE_WALK, ReplanReason.DELAY);
	}

	@Test
	@DisplayName("AC-EX-D3 허용값 밖 원소는 버리고 [WEATHER] 만 남는다")
	void unknownReasonsDropped() {
		givenReplanResponse("{\"reasons\":[\"DELETE_ALL\",\"reduce_walk\",\" WEATHER \",null,3,\"KEEP_GROUP_BUS\"]}");

		assertThat(service.interpretReplan(LlmFixtures.REPLAN_TEXT)).containsExactly(ReplanReason.WEATHER);
	}

	@ParameterizedTest(name = "AC-EX-D4 {0} → 빈 목록(null 아님)")
	@ValueSource(strings = {"{\"reasons\":[]}", "{}", "{\"reasons\":null}", "{\"reasons\":\"WEATHER\"}"})
	void uninterpretableGivesEmptyList(String body) {
		givenReplanResponse(body);

		assertThat(service.interpretReplan(LlmFixtures.REPLAN_TEXT)).isNotNull().isEmpty();
	}

	@ParameterizedTest(name = "AC-EX-D5 재계획 본문 [{0}] → LLM_CALL_FAILED")
	@FieldSource("MALFORMED_BODIES")
	void malformedReplanBodyFails(String body) {
		givenReplanResponse(body);

		assertLlmCallFailed(() -> service.interpretReplan(LlmFixtures.REPLAN_TEXT));
	}

	@Test
	@DisplayName("AC-EX-D6 공백 reasonText → 빈 목록, LLM 호출 0회")
	void blankReasonSkipsLlm() {
		assertThat(service.interpretReplan("  ")).isNotNull().isEmpty();
		verifyNoInteractions(llmClient);
	}

	@Test
	@DisplayName("AC-EX-D6 reasonText null → NullPointerException, LLM 호출 0회")
	void nullReasonThrowsNpe() {
		assertThatThrownBy(() -> service.interpretReplan(null)).isInstanceOf(NullPointerException.class);
		verifyNoInteractions(llmClient);
	}

	@Test
	@DisplayName("AC-EX-D7 complete(REPLAN_INTERPRETATION, REPLAN_SYSTEM_PROMPT, 원문) 을 정확히 1회 부른다")
	void replanCallShape() {
		givenReplanResponse("{\"reasons\":[\"REDUCE_WALK\"]}");

		service.interpretReplan(LlmFixtures.REPLAN_TEXT);

		verify(llmClient, times(1)).complete(LlmStep.REPLAN_INTERPRETATION, ExtractionPrompts.REPLAN_SYSTEM_PROMPT,
				LlmFixtures.REPLAN_TEXT);
		assertThat(ExtractionPrompts.REPLAN_SYSTEM_PROMPT).isEqualTo(LlmFixtures.REPLAN_SYSTEM_PROMPT_TEXT);
	}

	@Test
	@DisplayName("AC-EX-D8 반환 목록은 불변이다(add → UnsupportedOperationException)")
	void replanResultIsImmutable() {
		givenReplanResponse("{\"reasons\":[\"DELAY\"]}");

		List<ReplanReason> result = service.interpretReplan(LlmFixtures.REPLAN_TEXT);

		assertThatThrownBy(() -> result.add(ReplanReason.WEATHER)).isInstanceOf(UnsupportedOperationException.class);
	}

	// ================= L1. 로그에 원문·추출 값 없음

	@Test
	@DisplayName("AC-EX-L1 추출 성공 INFO 에 개수·시간만 있고 원문·추출 값은 어떤 로그에도 없다")
	void extractLogsCountsOnly() {
		givenConditionResponse(LlmFixtures.FULL_RESPONSE);

		try (LogCapture logs = LogCapture.root()) {
			service.extract(LlmFixtures.SAMPLE_TEXT, null);

			assertThat(logs.messages()).anySatisfy(message -> assertThat(message).contains("requested=8")
					.contains("extracted=8").contains("elapsedMs="));
			assertThat(logs.fullTexts()).allSatisfy(text -> SENSITIVE_VALUES
					.forEach(value -> assertThat(text).doesNotContain(value)));
		}
	}

	@Test
	@DisplayName("AC-EX-L1 재계획 해석 INFO 에 codes=1 이 있고 원문은 없다")
	void interpretLogsCountOnly() {
		givenReplanResponse("{\"reasons\":[\"REDUCE_WALK\"]}");

		try (LogCapture logs = LogCapture.root()) {
			service.interpretReplan(LlmFixtures.REPLAN_TEXT);

			assertThat(logs.messages()).anySatisfy(message -> assertThat(message).contains("codes=1"));
			assertThat(logs.fullTexts()).allSatisfy(text -> assertThat(text)
					.doesNotContain(LlmFixtures.REPLAN_TEXT).doesNotContain("다리가"));
		}
	}
}
