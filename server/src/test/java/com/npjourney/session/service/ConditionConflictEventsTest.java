package com.npjourney.session.service;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.record.entity.EventLog;
import com.npjourney.session.policy.ConditionConflict;
import java.util.List;
import java.util.TreeSet;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.JsonNode;

@DisplayName("ConditionConflictEvents 단위 테스트 (충돌 1건 → event_log 1행)")
class ConditionConflictEventsTest {

	private static final String USER_ID = "user-a";
	private static final String SESSION_ID = "session-1";

	@Test
	@DisplayName("AC-F1 이벤트 타입은 condition_conflict 상수다")
	void eventTypeConstant() {
		assertThat(ConditionConflictEvents.EVENT_TYPE).isEqualTo("condition_conflict");
	}

	@Test
	@DisplayName("AC-F1·F9 userId·sessionId 는 인자 그대로, journeyId 는 null, 타입은 condition_conflict")
	void buildsEventLogHeader() {
		EventLog event = ConditionConflictEvents.of(USER_ID, SESSION_ID,
				new ConditionConflict("foodPref", "한식", "중식"));

		assertThat(event.getUserId()).isEqualTo(USER_ID);
		assertThat(event.getSessionId()).isEqualTo(SESSION_ID);
		assertThat(event.getJourneyId()).isNull();
		assertThat(event.getEventType()).isEqualTo("condition_conflict");
	}

	@Test
	@DisplayName("AC-F1 payload 는 정확히 4키(sessionId, field, formValue, extractedValue)이고 모두 문자열이다")
	void payloadHasExactlyFourStringKeys() {
		EventLog event = ConditionConflictEvents.of(USER_ID, SESSION_ID,
				new ConditionConflict("foodPref", "한식", "중식"));

		JsonNode payload = ApiJson.parse(event.getPayload());
		assertThat(ApiJson.keys(payload)).isEqualTo(new TreeSet<>(List.of("sessionId", "field", "formValue",
				"extractedValue")));
		assertThat(payload.get("sessionId").stringValue()).isEqualTo(SESSION_ID);
		assertThat(payload.get("field").stringValue()).isEqualTo("foodPref");
		assertThat(payload.get("formValue").stringValue()).isEqualTo("한식");
		assertThat(payload.get("extractedValue").stringValue()).isEqualTo("중식");
	}

	@Test
	@DisplayName("AC-F2 enum 충돌 값은 name() 문자열 그대로 담긴다")
	void enumConflictValues() {
		EventLog event = ConditionConflictEvents.of(USER_ID, SESSION_ID,
				new ConditionConflict("maxWalkLevel", "NORMAL", "HARD"));

		JsonNode payload = ApiJson.parse(event.getPayload());
		assertThat(payload.get("field").stringValue()).isEqualTo("maxWalkLevel");
		assertThat(payload.get("formValue").stringValue()).isEqualTo("NORMAL");
		assertThat(payload.get("extractedValue").stringValue()).isEqualTo("HARD");
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"따옴표 \" 포함", "역슬래시 \\ 포함", "개행\n과 탭\t포함", "한글 🍜 이모지 😀", "{\"a\":1} JSON 모양",
			"</script> 와 유니코드  "})
	@DisplayName("AC-F6 값에 따옴표·역슬래시·개행·한글·이모지가 있어도 payload 는 유효한 JSON 이고 값이 원문과 같다")
	void payloadEscapesSpecialCharacters(String raw) {
		EventLog event = ConditionConflictEvents.of(USER_ID, SESSION_ID, new ConditionConflict("foodPref", raw, raw + "X"));

		JsonNode payload = ApiJson.parse(event.getPayload());
		assertThat(payload.get("formValue").stringValue()).isEqualTo(raw);
		assertThat(payload.get("extractedValue").stringValue()).isEqualTo(raw + "X");
		assertThat(payload.get("field").stringValue()).isEqualTo("foodPref");
	}

	@Test
	@DisplayName("AC-F6 sessionId 에 특수문자가 있어도 payload 는 유효한 JSON 이다")
	void sessionIdIsEscapedToo() {
		String weirdSessionId = "s\"1\\\n";

		EventLog event = ConditionConflictEvents.of(USER_ID, weirdSessionId, new ConditionConflict("region", "a", "b"));

		assertThat(ApiJson.parse(event.getPayload()).get("sessionId").stringValue()).isEqualTo(weirdSessionId);
	}

	@Test
	@DisplayName("같은 입력은 같은 payload 를 만든다(결정론)")
	void deterministicPayload() {
		ConditionConflict conflict = new ConditionConflict("travelStyle", "사진 위주", "야경");

		assertThat(ConditionConflictEvents.of(USER_ID, SESSION_ID, conflict).getPayload())
				.isEqualTo(ConditionConflictEvents.of(USER_ID, SESSION_ID, conflict).getPayload());
	}
}
