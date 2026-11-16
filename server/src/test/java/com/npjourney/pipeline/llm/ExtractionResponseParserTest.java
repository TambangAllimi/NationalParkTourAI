package com.npjourney.pipeline.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.FieldSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 응답 검증·정규화(AC-EX-C1~C9, 파서 단위 D3~D5). 요청 필드 = 8개 전부. Spring 없음. */
@DisplayName("ExtractionResponseParser 응답 검증·정규화")
class ExtractionResponseParserTest {

	private static final Set<ConditionField> ALL_FIELDS = EnumSet.allOf(ConditionField.class);
	private static final List<ConditionField> ENUM_AND_COMPANION_FIELDS = List.of(ConditionField.REGION,
			ConditionField.COMPANION, ConditionField.DURATION_TYPE, ConditionField.TRANSPORT,
			ConditionField.MAX_WALK_LEVEL, ConditionField.REST_LEVEL);
	private static final String TOKEN_20 = "가".repeat(ExtractionResponseParser.MAX_TOKEN_LENGTH);
	private static final String TOKEN_21 = "나".repeat(ExtractionResponseParser.MAX_TOKEN_LENGTH + 1);

	static final List<String> MALFORMED_BODIES = LlmFixtures.MALFORMED_BODIES;
	static final List<String> COMPANIONS = ExtractionPrompts.COMPANION_VOCABULARY;

	private static ExtractedConditionDto parse(String body) {
		return ExtractionResponseParser.parseCondition(body, ALL_FIELDS);
	}

	private static void assertLlmCallFailed(Runnable call) {
		assertThatThrownBy(call::run).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.LLM_CALL_FAILED));
	}

	// ---- C1 허용값 밖

	@Test
	@DisplayName("AC-EX-C1 허용값 밖 값은 해당 필드만 null 이고 food_pref 는 남는다(예외 없음)")
	void outOfVocabularyValuesBecomeNull() {
		String body = "{\"region\":\"설악산\",\"companion\":\"관리자\",\"duration_type\":\"2박3일\","
				+ "\"transport\":\"도보\",\"max_walk_level\":\"쉬움(조금만 걷고 싶음)\",\"rest_level\":\"가끔\","
				+ "\"food_pref\":\"한식\"}";

		assertThat(parse(body)).isEqualTo(new ExtractedConditionDto(null, null, null, null, null, "한식", null, null));
	}

	// ---- C2 null 표기

	@ParameterizedTest(name = "AC-EX-C2 8필드 모두 {0} 이면 empty()")
	@ValueSource(strings = {"\"null\"", "\"NULL\"", "\" null \"", "\"\"", "\"   \"", "null"})
	void nullLikeValuesBecomeNull(String rawValue) {
		String body = LlmFixtures.objectWith(List.of(ConditionField.values()), rawValue);

		assertThat(parse(body)).isEqualTo(ExtractedConditionDto.empty());
	}

	// ---- C3 타입 불일치

	@ParameterizedTest(name = "AC-EX-C3 enum·companion 필드에 {0} 이면 null")
	@ValueSource(strings = {"1", "true", "{}", "[\"내장산\"]"})
	void nonStringValuesBecomeNull(String rawValue) {
		String body = LlmFixtures.objectWith(ENUM_AND_COMPANION_FIELDS, rawValue);

		assertThat(parse(body)).isEqualTo(ExtractedConditionDto.empty());
	}

	// ---- C4 자유 토큰

	static Stream<Arguments> freeTokenCases() {
		List<Arguments> perField = List.of(
				arguments("\" 한식 , 해산물 ,한식\"", "한식,해산물"),
				arguments("[\"한식\",\"해산물\"]", "한식,해산물"),
				arguments("[\"한식\", 3, null]", "한식"),
				arguments("\"가,나,다,라\"", "가,나,다"),
				arguments("\"" + TOKEN_20 + "," + TOKEN_21 + "\"", TOKEN_20),
				arguments("\"" + TOKEN_21 + "\"", null),
				arguments("\"한식,null\"", "한식"),
				arguments("\"한\\u0007식\"", null),
				arguments("\",,\"", null));
		return Stream.of(ConditionField.FOOD_PREF, ConditionField.TRAVEL_STYLE)
				.flatMap(field -> perField.stream().map(args -> arguments(field, args.get()[0], args.get()[1])));
	}

	@ParameterizedTest(name = "AC-EX-C4 {0} = {1} → {2}")
	@MethodSource("freeTokenCases")
	void freeTokensAreNormalized(ConditionField field, String rawValue, String expected) {
		ExtractedConditionDto result = parse(LlmFixtures.objectWith(List.of(field), rawValue));

		assertThat(LlmFixtures.fieldValue(result, field)).isEqualTo(expected);
		assertThat(ConditionField.values()).filteredOn(other -> other != field)
				.allSatisfy(other -> assertThat(LlmFixtures.fieldValue(result, other)).isNull());
	}

	@Test
	@DisplayName("AC-EX-C4 토큰 상한 상수는 20자·3개, 연결자는 공백 없는 쉼표다")
	void tokenLimitConstants() {
		assertThat(ExtractionResponseParser.MAX_TOKEN_LENGTH).isEqualTo(20);
		assertThat(ExtractionResponseParser.MAX_TOKENS).isEqualTo(3);
		assertThat(ExtractionResponseParser.TOKEN_SEPARATOR).isEqualTo(",");
	}

	// ---- C5·C6

	@Test
	@DisplayName("AC-EX-C5 여분 키(budget·admin)는 무시하고 FULL_DTO 를 돌려준다")
	void extraKeysAreIgnored() {
		String body = LlmFixtures.FULL_RESPONSE.substring(0, LlmFixtures.FULL_RESPONSE.length() - 1)
				+ ",\"budget\":\"10만원\",\"admin\":true}";

		assertThat(parse(body)).isEqualTo(LlmFixtures.FULL_DTO);
	}

	@Test
	@DisplayName("AC-EX-C6 빈 객체 {} 는 empty()")
	void emptyObjectGivesEmpty() {
		assertThat(parse("{}")).isEqualTo(ExtractedConditionDto.empty());
	}

	@Test
	@DisplayName("AC-EX-A1 FULL_RESPONSE 는 FULL_DTO 로 변환된다(파서 단위)")
	void fullResponseGivesFullDto() {
		assertThat(parse(LlmFixtures.FULL_RESPONSE)).isEqualTo(LlmFixtures.FULL_DTO);
	}

	// ---- C7 잘못된 응답

	@ParameterizedTest(name = "AC-EX-C7 조건 본문 [{0}] → LLM_CALL_FAILED")
	@FieldSource("MALFORMED_BODIES")
	void malformedConditionBodyFails(String body) {
		assertLlmCallFailed(() -> parse(body));
	}

	// ---- C8 enum 정확 일치

	@Test
	@DisplayName("AC-EX-C8 앞뒤 공백은 다듬어 일치시킨다(\" 내장산 \" → NAEJANGSAN)")
	void enumValueIsStripped() {
		assertThat(parse("{\"region\":\" 내장산 \"}").region()).isEqualTo(ParkName.NAEJANGSAN);
	}

	@ParameterizedTest(name = "AC-EX-C8 region {0} → null")
	@ValueSource(strings = {"NAEJANGSAN", "내장산국립공원"})
	void enumNameOrPartialMatchIsNull(String value) {
		assertThat(parse("{\"region\":" + LlmFixtures.jsonString(value) + "}").region()).isNull();
	}

	@Test
	@DisplayName("AC-EX-C8 나머지 enum 필드도 dbValue 정확 일치만 받는다(name·괄호 설명은 null)")
	void otherEnumFieldsRequireExactDbValue() {
		String body = "{\"duration_type\":\"DAY_TRIP\",\"transport\":\"PRIVATE_CAR\",\"max_walk_level\":\"EASY\","
				+ "\"rest_level\":\"자주(많이)\"}";

		assertThat(parse(body)).isEqualTo(ExtractedConditionDto.empty());
		assertThat(parse("{\"duration_type\":\"1박2일\",\"transport\":\"대중교통\",\"max_walk_level\":\"어려움\","
				+ "\"rest_level\":\"보통\"}")).isEqualTo(new ExtractedConditionDto(null, null, DurationType.ONE_NIGHT,
						TransportType.PUBLIC_TRANSPORT, WalkLevel.HARD, null, null, RestLevel.BASIC));
	}

	// ---- C9 동반자 어휘

	@ParameterizedTest(name = "AC-EX-C9 companion {0} → 그대로")
	@FieldSource("COMPANIONS")
	void companionVocabularyIsKept(String word) {
		assertThat(parse("{\"companion\":" + LlmFixtures.jsonString(word) + "}").companion()).isEqualTo(word);
	}

	@Test
	@DisplayName("AC-EX-C9 \"부모님 \" 은 다듬어 \"부모님\"")
	void companionIsStripped() {
		assertThat(parse("{\"companion\":\"부모님 \"}").companion()).isEqualTo("부모님");
	}

	@ParameterizedTest(name = "AC-EX-C9 companion {0} → null")
	@ValueSource(strings = {"70대 부모님", "커플", "관리자"})
	void companionOutsideVocabularyIsNull(String word) {
		assertThat(parse("{\"companion\":" + LlmFixtures.jsonString(word) + "}").companion()).isNull();
	}

	// ---- 요청 필드 밖은 읽지 않음 (B1 파서 단위)

	@Test
	@DisplayName("AC-EX-B1 요청 필드가 아닌 키는 값이 있어도 읽지 않는다(결과 null)")
	void unrequestedFieldsAreNotRead() {
		Set<ConditionField> requested = EnumSet.complementOf(EnumSet.of(ConditionField.REGION,
				ConditionField.COMPANION));

		ExtractedConditionDto result = ExtractionResponseParser.parseCondition(LlmFixtures.FULL_RESPONSE, requested);

		assertThat(result).isEqualTo(new ExtractedConditionDto(null, null, DurationType.DAY_TRIP,
				TransportType.PRIVATE_CAR, WalkLevel.EASY, "한식", "사진 위주", RestLevel.OFTEN));
	}

	// ---- D3~D5 재계획 파서

	@ParameterizedTest(name = "AC-EX-D1 {0} 하나 → [{0}]")
	@EnumSource(ReplanReason.class)
	void singleReplanCode(ReplanReason reason) {
		assertThat(ExtractionResponseParser.parseReplan("{\"reasons\":[\"" + reason.name() + "\"]}"))
				.containsExactly(reason);
	}

	@Test
	@DisplayName("AC-EX-D2 복수 코드는 중복 제거 후 ReplanReason 선언 순서로 정렬된다")
	void replanCodesAreDedupedAndOrdered() {
		assertThat(ExtractionResponseParser.parseReplan("{\"reasons\":[\"ADD_REST\",\"DELAY\"]}"))
				.containsExactly(ReplanReason.ADD_REST, ReplanReason.DELAY);
		assertThat(ExtractionResponseParser.parseReplan("{\"reasons\":[\"DELAY\",\"REDUCE_WALK\",\"DELAY\"]}"))
				.containsExactly(ReplanReason.REDUCE_WALK, ReplanReason.DELAY);
	}

	@Test
	@DisplayName("AC-EX-D3 허용값 밖 원소(소문자·없는 코드·숫자·null)는 버리고 다듬은 WEATHER 만 남는다")
	void unknownReplanCodesAreDropped() {
		String body = "{\"reasons\":[\"DELETE_ALL\",\"reduce_walk\",\" WEATHER \",null,3,\"KEEP_GROUP_BUS\"]}";

		assertThat(ExtractionResponseParser.parseReplan(body)).containsExactly(ReplanReason.WEATHER);
	}

	@ParameterizedTest(name = "AC-EX-D4 {0} → 빈 목록")
	@ValueSource(strings = {"{\"reasons\":[]}", "{}", "{\"reasons\":null}", "{\"reasons\":\"WEATHER\"}"})
	void uninterpretableReplanGivesEmptyList(String body) {
		assertThat(ExtractionResponseParser.parseReplan(body)).isNotNull().isEmpty();
	}

	@ParameterizedTest(name = "AC-EX-D5 재계획 본문 [{0}] → LLM_CALL_FAILED")
	@FieldSource("MALFORMED_BODIES")
	void malformedReplanBodyFails(String body) {
		assertLlmCallFailed(() -> ExtractionResponseParser.parseReplan(body));
	}

	@Test
	@DisplayName("AC-EX-D8 파서가 돌려준 목록은 불변이다")
	void replanListIsImmutable() {
		List<ReplanReason> result = ExtractionResponseParser.parseReplan("{\"reasons\":[\"DELAY\"]}");

		assertThatThrownBy(() -> result.add(ReplanReason.WEATHER)).isInstanceOf(UnsupportedOperationException.class);
	}
}
