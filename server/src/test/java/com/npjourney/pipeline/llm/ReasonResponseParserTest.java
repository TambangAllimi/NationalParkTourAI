package com.npjourney.pipeline.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.pipeline.llm.ReasonResponseParser.DiscardRule;
import com.npjourney.pipeline.llm.ReasonResponseParser.ParsedReason;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * Step E 응답 검증(AC-RE-B1~B8) + ParsedReason 불변식. userPrompt 는 NAEJANG 2번 슬롯(숫자 5·2·60·15)이다.
 * Spring 없음.
 */
@DisplayName("ReasonResponseParser 응답 검증·정규화")
class ReasonResponseParserTest {

	private static final String PROMPT = ReasonFixtures.NAEJANG_PROMPT_2;
	private static final String HANGUL = "가";
	private static final String EMOJI = "😀";

	private static ParsedReason parse(String body) {
		return ReasonResponseParser.parse(body, PROMPT);
	}

	private static ParsedReason parseReason(String reason) {
		return parse(ReasonFixtures.reasonBody(reason));
	}

	private static void assertAccepted(ParsedReason parsed, String expected) {
		assertThat(parsed.accepted()).isTrue();
		assertThat(parsed.reason()).isEqualTo(expected);
		assertThat(parsed.discardRule()).isNull();
	}

	private static void assertDiscarded(ParsedReason parsed, DiscardRule rule) {
		assertThat(parsed.accepted()).isFalse();
		assertThat(parsed.discardRule()).isEqualTo(rule);
		assertThat(parsed.reason()).isNull();
	}

	// ---- 상수 · ParsedReason 불변식 (S2 완성분)

	@Test
	@DisplayName("상수: MAX_REASON_CODE_POINTS 150, BLOCKED_WORDS 10개(Handoff 2.3 순서)")
	void constants() {
		assertThat(ReasonResponseParser.MAX_REASON_CODE_POINTS).isEqualTo(150);
		assertThat(ReasonResponseParser.BLOCKED_WORDS).containsExactly("경치", "경관", "풍경", "역사", "문화", "메뉴",
				"가격", "요금", "운영시간", "영업시간");
		assertThat(DiscardRule.values()).containsExactly(DiscardRule.MALFORMED, DiscardRule.BLANK,
				DiscardRule.TOO_LONG, DiscardRule.UNKNOWN_NUMBER, DiscardRule.BLOCKED_WORD);
	}

	@Test
	@DisplayName("ParsedReason: accepted(문장)·discarded(규칙) 팩토리와 accepted() 판정")
	void parsedReasonFactories() {
		assertAccepted(ParsedReason.accepted("문장"), "문장");
		assertDiscarded(ParsedReason.discarded(DiscardRule.BLANK), DiscardRule.BLANK);
	}

	@Test
	@DisplayName("ParsedReason: reason·discardRule 이 둘 다 null 이거나 둘 다 있으면 IllegalArgumentException")
	void parsedReasonRequiresExactlyOne() {
		assertThatThrownBy(() -> new ParsedReason(null, null)).isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> new ParsedReason("문장", DiscardRule.MALFORMED))
				.isInstanceOf(IllegalArgumentException.class);
		assertThatThrownBy(() -> ParsedReason.accepted(null)).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> ParsedReason.discarded(null)).isInstanceOf(NullPointerException.class);
	}

	// ---- B1

	@Test
	@DisplayName("AC-RE-B1 줄바꿈·연속 공백·앞뒤 공백을 정규화해 채택한다")
	void acceptsAndNormalizesWhitespace() {
		ParsedReason parsed = parse("{\"reason\":\"  점심 시간대에\\n 60분 동안   쉬어 가도록 넣었습니다. \"}");

		assertAccepted(parsed, "점심 시간대에 60분 동안 쉬어 가도록 넣었습니다.");
	}

	@Test
	@DisplayName("AC-RE-B1 여분 키(source·seqNo)는 무시하고 채택한다")
	void ignoresExtraKeys() {
		ParsedReason parsed = parse(
				"{\"reason\":\"" + ReasonFixtures.OK_REASON + "\",\"source\":\"PLAN_A_공단\",\"seqNo\":9}");

		assertAccepted(parsed, ReasonFixtures.OK_REASON);
	}

	// ---- B2

	@ParameterizedTest(name = "AC-RE-B2 [{0}] → MALFORMED, 예외 없음")
	@ValueSource(strings = {"not json", "{\"reason\":", "[]", "\"text\"", "123", "null", "{}", "{\"reason\":null}",
			"{\"reason\":3}", "{\"reason\":[\"a\"]}", "{\"text\":\"…\"}"})
	void malformedBodies(String body) {
		assertDiscarded(parse(body), DiscardRule.MALFORMED);
	}

	// ---- B3

	@ParameterizedTest(name = "AC-RE-B3 [{0}] → BLANK")
	@ValueSource(strings = {"{\"reason\":\"\"}", "{\"reason\":\"   \\n\\t\"}"})
	void blankReasons(String body) {
		assertDiscarded(parse(body), DiscardRule.BLANK);
	}

	// ---- B4

	@Test
	@DisplayName("AC-RE-B4 제어 문자(\\u0007) 포함 → MALFORMED")
	void controlCharacterIsMalformed() {
		assertDiscarded(parse("{\"reason\":\"점심\\u0007시간\"}"), DiscardRule.MALFORMED);
	}

	// ---- B5

	@Test
	@DisplayName("AC-RE-B5 한글 150자 → 채택, 151자 → TOO_LONG")
	void lengthBoundaryInChars() {
		assertAccepted(parseReason(HANGUL.repeat(150)), HANGUL.repeat(150));
		assertDiscarded(parseReason(HANGUL.repeat(151)), DiscardRule.TOO_LONG);
	}

	@Test
	@DisplayName("AC-RE-B5 코드 포인트 기준: 149자+😀(150) → 채택, 150자+😀(151) → TOO_LONG")
	void lengthCountsCodePoints() {
		assertAccepted(parseReason(HANGUL.repeat(149) + EMOJI), HANGUL.repeat(149) + EMOJI);
		assertDiscarded(parseReason(HANGUL.repeat(150) + EMOJI), DiscardRule.TOO_LONG);
	}

	@Test
	@DisplayName("AC-RE-B5 정규화 전 151자 초과여도 정규화 후 150자 이하면 채택")
	void lengthIsCheckedAfterNormalization() {
		String raw = "  " + HANGUL.repeat(74) + "      " + HANGUL.repeat(75) + "  ";
		assertThat(raw.codePointCount(0, raw.length())).isGreaterThan(151);

		assertAccepted(parseReason(raw), HANGUL.repeat(74) + " " + HANGUL.repeat(75));
	}

	// ---- B6

	@ParameterizedTest(name = "AC-RE-B6 프롬프트에 있는 숫자만 쓴 [{0}] → 채택")
	@ValueSource(strings = {"60분 동안 머뭅니다.", "5곳 중 2번째로 넣었습니다.", "이동은 15분입니다.", "숫자가 없는 문장입니다."})
	void knownNumbersAccepted(String reason) {
		assertAccepted(parseReason(reason), reason);
	}

	@ParameterizedTest(name = "AC-RE-B6 프롬프트에 없는 숫자 [{0}] → UNKNOWN_NUMBER")
	@ValueSource(strings = {"1시간 동안 머뭅니다.", "오후 1시 25분에 도착합니다.", "약 1.2km 거리입니다.", "600분"})
	void unknownNumbersDiscarded(String reason) {
		assertDiscarded(parseReason(reason), DiscardRule.UNKNOWN_NUMBER);
	}

	// ---- B7

	static Stream<String> blockedWords() {
		return ReasonResponseParser.BLOCKED_WORDS.stream();
	}

	@ParameterizedTest(name = "AC-RE-B7 금지어 [{0}] 포함 → BLOCKED_WORD")
	@MethodSource("blockedWords")
	void blockedWordDiscarded(String word) {
		assertDiscarded(parseReason("앞뒤 일정 사이에 " + word + "을 즐기실 수 있습니다."), DiscardRule.BLOCKED_WORD);
	}

	@ParameterizedTest(name = "AC-RE-B7 부분 문자열 금지어 [{0}] → BLOCKED_WORD")
	@ValueSource(strings = {"자연 경관을 감상하도록 넣었습니다.", "역사와 문화를 느끼도록 넣었습니다."})
	void blockedWordAsSubstring(String reason) {
		assertDiscarded(parseReason(reason), DiscardRule.BLOCKED_WORD);
	}

	@Test
	@DisplayName("AC-RE-B7 목록 밖 표현(음식·분위기)은 채택한다")
	void wordsOutsideListAccepted() {
		String reason = "맛있는 음식과 여유로운 분위기를 즐기도록 넣었습니다.";

		assertAccepted(parseReason(reason), reason);
	}

	// ---- B8

	@Test
	@DisplayName("AC-RE-B8 151자이면서 금지어 포함 → TOO_LONG(먼저 걸린 규칙)")
	void lengthRuleBeforeBlockedWord() {
		assertDiscarded(parseReason("경치" + HANGUL.repeat(149)), DiscardRule.TOO_LONG);
	}

	@Test
	@DisplayName("AC-RE-B8 미지의 숫자 + 금지어 → UNKNOWN_NUMBER(먼저 걸린 규칙)")
	void numberRuleBeforeBlockedWord() {
		assertDiscarded(parseReason("1시간 동안 경치를 즐기실 수 있습니다."), DiscardRule.UNKNOWN_NUMBER);
	}

	@Test
	@DisplayName("AC-RE-B8 제어 문자 + 151자 → MALFORMED(길이보다 먼저)")
	void controlCharacterBeforeLength() {
		assertDiscarded(parse("{\"reason\":\"" + HANGUL.repeat(151) + "\\u0007\"}"), DiscardRule.MALFORMED);
	}
}
