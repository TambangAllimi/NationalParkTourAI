package com.npjourney.pipeline.llm;

import static com.npjourney.record.support.StoryFixtures.OK_STORY;
import static com.npjourney.record.support.StoryFixtures.storyBody;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.npjourney.pipeline.llm.StoryResponseParser.ParsedStory;
import com.npjourney.pipeline.llm.StoryResponseParser.RejectRule;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

/** Step F 응답 검증·정규화(AC-ST-C1~C7). 규칙 순서는 Handoff 2.9 표. Spring 없음. */
@DisplayName("StoryResponseParser 검증·정규화 (단위)")
class StoryResponseParserTest {

	private static final String EMOJI = "😀";

	private static void assertAccepted(String body, String expectedStory) {
		ParsedStory parsed = StoryResponseParser.parse(body);

		assertThat(parsed.accepted()).as("accepted: %s", body).isTrue();
		assertThat(parsed.story()).isEqualTo(expectedStory);
		assertThat(parsed.rejectRule()).isNull();
	}

	private static void assertRejected(String body, RejectRule expected) {
		ParsedStory parsed = StoryResponseParser.parse(body);

		assertThat(parsed.accepted()).as("rejected: %s", body).isFalse();
		assertThat(parsed.rejectRule()).isEqualTo(expected);
		assertThat(parsed.story()).isNull();
	}

	// ---- C1

	@Test
	@DisplayName("AC-ST-C1 CRLF·줄 끝 공백·3개 이상 줄바꿈·앞뒤 공백을 정규화해 채택한다")
	void normalizesAndAccepts() {
		String body = "{\"story\":\"  첫 문단이다. \\r\\n\\r\\n\\r\\n\\n둘째 문단이다.  \\n셋째 줄이다. \"}";

		assertAccepted(body, "첫 문단이다.\n\n둘째 문단이다.\n셋째 줄이다.");
	}

	@Test
	@DisplayName("AC-ST-C1 여분 키(title)는 무시하고 채택한다")
	void ignoresExtraKeys() {
		assertAccepted("{\"story\":\"오늘은 국화회관에 들렀다.\",\"title\":\"x\"}", "오늘은 국화회관에 들렀다.");
	}

	@Test
	@DisplayName("AC-ST-C1 OK_STORY 는 그대로 채택된다(문단 구분 \\n\\n 유지)")
	void acceptsOkStory() {
		assertAccepted(storyBody(OK_STORY), OK_STORY);
	}

	@Test
	@DisplayName("AC-ST-C1 줄 끝 탭도 정규화로 지운다(\\t\\n → \\n)")
	void trailingTabIsRemoved() {
		assertAccepted(storyBody("첫 줄이다.\t\n둘째 줄이다."), "첫 줄이다.\n둘째 줄이다.");
	}

	// ---- C2

	@ParameterizedTest(name = "AC-ST-C2 {0} → MALFORMED, 예외 없음")
	@ValueSource(strings = {"not json", "{\"story\":\"잘린 본문", "[]", "\"text\"", "123", "null", "{}",
			"{\"story\":null}", "{\"story\":3}", "{\"story\":[\"a\"]}", "{\"title\":\"제목\",\"content\":\"본문\"}", ""})
	void malformed(String body) {
		assertThatCode(() -> StoryResponseParser.parse(body)).doesNotThrowAnyException();
		assertRejected(body, RejectRule.MALFORMED);
	}

	// ---- C3

	@ParameterizedTest(name = "AC-ST-C3 {0} → BLANK")
	@ValueSource(strings = {"{\"story\":\"\"}", "{\"story\":\" \\n\\n \"}"})
	void blank(String body) {
		assertRejected(body, RejectRule.BLANK);
	}

	// ---- C4

	@ParameterizedTest(name = "AC-ST-C4 제어 문자 {0} → MALFORMED")
	@ValueSource(strings = {"본문\u0007이다", "본문\t이다"})
	void controlCharacters(String story) {
		assertRejected(storyBody(story), RejectRule.MALFORMED);
	}

	@Test
	@DisplayName("AC-ST-C4 \\n 만 있으면 채택")
	void newlineIsAllowed() {
		assertAccepted(storyBody("본문이다.\n다음 줄이다."), "본문이다.\n다음 줄이다.");
	}

	// ---- C5

	@Test
	@DisplayName("AC-ST-C5 한글 2000 코드 포인트 → 채택, 2001 → TOO_LONG")
	void lengthBoundary() {
		assertAccepted(storyBody("가".repeat(2000)), "가".repeat(2000));
		assertRejected(storyBody("가".repeat(2001)), RejectRule.TOO_LONG);
	}

	@Test
	@DisplayName("AC-ST-C5 이모지는 코드 포인트 1개: 한글 1999 + 😀 → 채택, 2000 + 😀 → TOO_LONG")
	void lengthCountsCodePoints() {
		assertAccepted(storyBody("가".repeat(1999) + EMOJI), "가".repeat(1999) + EMOJI);
		assertRejected(storyBody("가".repeat(2000) + EMOJI), RejectRule.TOO_LONG);
	}

	@Test
	@DisplayName("AC-ST-C5 정규화로 줄어 2000 이하가 되면 채택")
	void lengthAfterNormalization() {
		assertAccepted(storyBody("   " + "가".repeat(2000) + "  \n\n\n"), "가".repeat(2000));
	}

	// ---- C6

	@Test
	@DisplayName("AC-ST-C6 영어 문단 → NOT_KOREAN")
	void englishIsRejected() {
		assertRejected(storyBody("Today we walked along the autumn trail and visited the market."),
				RejectRule.NOT_KOREAN);
	}

	@Test
	@DisplayName("AC-ST-C6 한국어 문장 속 영문 약어(비율 0.8 이상) → 채택")
	void koreanWithAcronymIsAccepted() {
		// 한글 16 / 글자 19 = 0.84. (Handoff 예시 "KTX를 타고 내장산에 갔다." 는 9/12 = 0.75 라 2.9 규칙상 거절된다 — 증거 보고서 메모)
		assertAccepted(storyBody("KTX를 타고 내장산 탐방로 입구에 도착했다."), "KTX를 타고 내장산 탐방로 입구에 도착했다.");
	}

	@Test
	@DisplayName("AC-ST-C6 경계: 한글 8 + 영문 2 → 채택(0.8), 한글 7 + 영문 3 → NOT_KOREAN(0.7)")
	void ratioBoundary() {
		assertAccepted(storyBody("가나다라마바사아ab"), "가나다라마바사아ab");
		assertRejected(storyBody("가나다라마바사abc"), RejectRule.NOT_KOREAN);
	}

	@Test
	@DisplayName("AC-ST-C6 글자가 0개('123 !!!') → NOT_KOREAN")
	void noLetters() {
		assertRejected(storyBody("123 !!!"), RejectRule.NOT_KOREAN);
	}

	@Test
	@DisplayName("AC-ST-C6 숫자·문장부호는 비율 계산에서 빠진다")
	void digitsAndPunctuationAreIgnored() {
		String story = "가나다라 1234567890 !!! ... ??? 2026년";
		assertAccepted(storyBody(story), story);
	}

	// ---- C7

	@Test
	@DisplayName("AC-ST-C7 규칙 순서: 2001자 영어 → TOO_LONG(언어보다 길이가 먼저)")
	void lengthBeforeLanguage() {
		assertRejected(storyBody("a".repeat(2001)), RejectRule.TOO_LONG);
	}

	@Test
	@DisplayName("AC-ST-C7 규칙 순서: 제어 문자 + 영어 → MALFORMED(언어보다 제어 문자가 먼저)")
	void controlBeforeLanguage() {
		assertRejected(storyBody("Hello\u0007world"), RejectRule.MALFORMED);
	}

	@Test
	@DisplayName("AC-ST-C7 규칙 순서: 공백뿐인 본문은 언어 검사 전에 BLANK")
	void blankBeforeLanguage() {
		assertRejected(storyBody("\n\n\n"), RejectRule.BLANK);
	}
}
