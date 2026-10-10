package com.npjourney.session.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

@DisplayName("SES-02 condition_conflict 기록 (통합: event_log 행·payload 를 JdbcTemplate 으로 직접 확인)")
class SessionRefineConflictIntegrationTest extends ConditionIntegrationTestSupport {

	private static final String USER_TEXT = "자유 텍스트";

	private static ExtractedConditionDto food(String foodPref) {
		return new ExtractedConditionDto(null, null, null, null, null, foodPref, null, null);
	}

	@Test
	@DisplayName("AC-F1·F9 foodPref 한식 vs 중식: condition_conflict 정확히 1행, user_id=토큰 사용자, journey_id NULL, payload 4키 값 일치, 폼 값 한식 유지, llm_call 0행")
	void oneConflictOneRow() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSessionWith(guest.userId(), Map.of("food_pref", "한식"));
		givenExtraction(food("중식"));

		MvcResult result = postExtract(guest.token(), extractBody(sessionId, USER_TEXT));

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(data.get("foodPref").stringValue()).isEqualTo("한식");
		assertThat(sessionRow(sessionId).get("food_pref")).isEqualTo("한식");
		List<Map<String, Object>> rows = conflictRows(sessionId);
		assertThat(rows).hasSize(1);
		Map<String, Object> row = rows.get(0);
		assertThat(row.get("user_id")).isEqualTo(guest.userId());
		assertThat(row.get("journey_id")).isNull();
		assertThat(row.get("event_type")).isEqualTo("condition_conflict");
		JsonNode payload = payloadOf(row);
		assertThat(ApiJson.keys(payload)).containsExactly("extractedValue", "field", "formValue", "sessionId");
		assertThat(payload.get("sessionId").stringValue()).isEqualTo(sessionId);
		assertThat(payload.get("field").stringValue()).isEqualTo("foodPref");
		assertThat(payload.get("formValue").stringValue()).isEqualTo("한식");
		assertThat(payload.get("extractedValue").stringValue()).isEqualTo("중식");
		assertThat(countEvents(sessionId, "llm_call")).isZero();
	}

	@Test
	@DisplayName("AC-F2 enum 충돌: maxWalkLevel NORMAL(현재) vs HARD(추출) 는 name() 문자열로 기록된다")
	void enumConflictRecordsConstantNames() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSessionWith(guest.userId(), Map.of("max_walk_level", "보통"));
		givenExtraction(new ExtractedConditionDto(null, null, null, null, WalkLevel.HARD, null, null, null));

		ApiJson.successData(postExtract(guest.token(), extractBody(sessionId, USER_TEXT)), 200);

		List<Map<String, Object>> rows = conflictRows(sessionId);
		assertThat(rows).hasSize(1);
		JsonNode payload = payloadOf(rows.get(0));
		assertThat(payload.get("field").stringValue()).isEqualTo("maxWalkLevel");
		assertThat(payload.get("formValue").stringValue()).isEqualTo("NORMAL");
		assertThat(payload.get("extractedValue").stringValue()).isEqualTo("HARD");
		assertThat(sessionRow(sessionId).get("max_walk_level")).isEqualTo("보통");
	}

	@Test
	@DisplayName("AC-F3 충돌이 2개면 정확히 2행이고 event_id 순서가 컴포넌트 선언 순서(region, foodPref)와 같다")
	void twoConflictsTwoRows() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSessionWith(guest.userId(), Map.of("region", "내장산", "food_pref", "한식"));
		givenExtraction(new ExtractedConditionDto(ParkName.DEOGYUSAN, null, null, null, null, "중식", null, null));

		ApiJson.successData(postExtract(guest.token(), extractBody(sessionId, USER_TEXT)), 200);

		List<Map<String, Object>> rows = conflictRows(sessionId);
		assertThat(fieldsOf(rows)).containsExactly("region", "foodPref");
		assertThat(rows).allSatisfy(row -> assertThat(row.get("user_id")).isEqualTo(guest.userId()));
		assertThat(sessionRow(sessionId).get("region")).isEqualTo("내장산");
		assertThat(sessionRow(sessionId).get("food_pref")).isEqualTo("한식");
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"SAME_VALUE", "FILL_EMPTY", "EMPTY_RESULT", "CHIPS_ONLY", "NO_TEXT", "LLM_FAILURE",
			"BLANK_EXTRACTED"})
	@DisplayName("AC-F4 같은 값·비어 있는 곳 채움·추출 결과 없음·칩만·텍스트 없음·LLM 실패에서는 해당 세션의 condition_conflict 가 0행이다")
	void noConflictScenarios(String scenario) throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSessionWith(guest.userId(),
				scenario.equals("FILL_EMPTY") ? Map.of("region", "내장산") : Map.of("food_pref", "한식"));
		String text = USER_TEXT;
		String[] chips = {};
		switch (scenario) {
			case "SAME_VALUE" -> givenExtraction(food("한식"));
			case "FILL_EMPTY" -> givenExtraction(food("한식"));
			case "EMPTY_RESULT" -> givenExtraction(ExtractedConditionDto.empty());
			case "CHIPS_ONLY" -> {
				text = null;
				chips = new String[] {"PHOTO_FOCUS", "LUNCH_KOREAN"};
			}
			case "NO_TEXT" -> text = "   ";
			case "BLANK_EXTRACTED" -> givenExtraction(food("   "));
			default -> given(conditionExtraction.extract(any(), any()))
					.willThrow(new BusinessException(ErrorCode.LLM_CALL_FAILED));
		}

		ApiJson.successData(postExtract(guest.token(), extractBody(sessionId, text, chips)), 200);

		assertThat(conflictRows(sessionId)).isEmpty();
		assertThat(countEvents(sessionId, "condition_conflict")).isZero();
	}

	@Test
	@DisplayName("AC-F5 혼합: 비어 있던 companion 은 채워지고 충돌한 foodPref 는 폼 값을 유지하며 행 수는 충돌 수(1)와 같다")
	void mixedFillAndConflict() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSessionWith(guest.userId(), Map.of("food_pref", "한식"));
		givenExtraction(new ExtractedConditionDto(null, "부모님", null, null, null, "중식", null, RestLevel.OFTEN));

		JsonNode data = ApiJson.successData(postExtract(guest.token(), extractBody(sessionId, USER_TEXT)), 200);

		assertThat(data.get("companion").stringValue()).isEqualTo("부모님");
		assertThat(data.get("restLevel").stringValue()).isEqualTo("OFTEN");
		assertThat(data.get("foodPref").stringValue()).isEqualTo("한식");
		assertThat(conflictRows(sessionId)).hasSize(1);
		assertThat(fieldsOf(conflictRows(sessionId))).containsExactly("foodPref");
	}

	@Test
	@DisplayName("AC-F6 충돌 값에 따옴표·역슬래시·개행·한글·이모지가 있어도 payload 는 유효한 JSON 이고 payload->>'formValue'·'extractedValue' 가 원문과 같다")
	void payloadEscapesSpecialCharacters() throws Exception {
		Caller guest = newGuest();
		String formValue = "한식 \"집밥\" \\ 백반\n둘째 줄 🍚";
		String extractedValue = "중식 \"짜장\" \\ 짬뽕\n둘째 줄 🍜";
		String sessionId = insertSessionWith(guest.userId(), Map.of("food_pref", formValue));
		givenExtraction(food(extractedValue));

		ApiJson.successData(postExtract(guest.token(), extractBody(sessionId, USER_TEXT)), 200);

		List<Map<String, Object>> rows = conflictRows(sessionId);
		assertThat(rows).hasSize(1);
		Object eventId = rows.get(0).get("event_id");
		String storedForm = jdbc.queryForObject("select payload->>'formValue' from event_log where event_id = ?",
				String.class, eventId);
		String storedExtracted = jdbc.queryForObject("select payload->>'extractedValue' from event_log where event_id = ?",
				String.class, eventId);
		assertThat(storedForm).isEqualTo(formValue);
		assertThat(storedExtracted).isEqualTo(extractedValue);
		assertThat(payloadOf(rows.get(0)).get("formValue").stringValue()).isEqualTo(formValue);
	}

	@Test
	@DisplayName("AC-F7 칩이 채운 travelStyle \"사진 위주\" 와 다른 \"야경\" 이 추출되면 충돌 1행(formValue=사진 위주). 무시된 foodPref 칩은 행을 만들지 않는다")
	void conflictWithChipValue() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSessionWith(guest.userId(), Map.of("food_pref", "중식"));
		givenExtraction(new ExtractedConditionDto(null, null, null, null, null, null, "야경", null));

		JsonNode data = ApiJson.successData(
				postExtract(guest.token(), extractBody(sessionId, USER_TEXT, "PHOTO_FOCUS", "LUNCH_KOREAN")), 200);

		assertThat(data.get("travelStyle").stringValue()).isEqualTo("사진 위주");
		assertThat(data.get("foodPref").stringValue()).isEqualTo("중식");
		List<Map<String, Object>> rows = conflictRows(sessionId);
		assertThat(rows).hasSize(1);
		JsonNode payload = payloadOf(rows.get(0));
		assertThat(payload.get("field").stringValue()).isEqualTo("travelStyle");
		assertThat(payload.get("formValue").stringValue()).isEqualTo("사진 위주");
		assertThat(payload.get("extractedValue").stringValue()).isEqualTo("야경");
	}

	@Test
	@DisplayName("AC-F8 같은 요청을 다시 보내면 충돌 행이 다시 1행 쌓인다(중복 제거 안 함)")
	void repeatedCallsAccumulateRows() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSessionWith(guest.userId(), Map.of("food_pref", "한식"));
		givenExtraction(food("중식"));
		String body = extractBody(sessionId, USER_TEXT);

		ApiJson.successData(postExtract(guest.token(), body), 200);
		assertThat(conflictRows(sessionId)).hasSize(1);
		ApiJson.successData(postExtract(guest.token(), body), 200);

		assertThat(conflictRows(sessionId)).hasSize(2);
	}

	@Test
	@DisplayName("AC-F9 event_log.user_id 는 세션 소유자이고 SES-02 는 llm_call 이벤트를 쓰지 않는다")
	void eventOwnerIsSessionOwnerAndNoLlmCall() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionWith(owner.userId(), Map.of("food_pref", "한식"));
		givenExtraction(food("중식"));
		int eventsBefore = countAllEvents();

		ApiJson.successData(postExtract(owner.token(), extractBody(sessionId, USER_TEXT, "PHOTO_FOCUS")), 200);

		assertThat(conflictRows(sessionId)).allSatisfy(row -> assertThat(row.get("user_id")).isEqualTo(owner.userId()));
		assertThat(countEvents(sessionId, "llm_call")).isZero();
		assertThat(countAllEvents()).isEqualTo(eventsBefore + 1);
	}
}
