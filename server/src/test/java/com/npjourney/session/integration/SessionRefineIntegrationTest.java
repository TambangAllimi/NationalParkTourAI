package com.npjourney.session.integration;

import static com.npjourney.session.support.ConditionFixtures.REFINE_CONTRACT;
import static com.npjourney.session.support.SessionFixtures.contractCreateBody;
import static com.npjourney.session.support.SessionFixtures.contractNode;
import static com.npjourney.session.support.SessionFixtures.without;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.session.support.ContractAssertions;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.node.ObjectNode;

@DisplayName("SES-02 보완 입력 (통합: 실제 Security·PostgreSQL·Flyway, ConditionExtraction 은 Mockito mock)")
class SessionRefineIntegrationTest extends ConditionIntegrationTestSupport {

	private static final String SECRET_DETAIL = "SECRET-LLM-DETAIL-9f3a";
	private static final String USER_TEXT = "사진 찍기 좋은 곳으로, 중간중간 자주 쉬고 싶어요";

	private static ExtractedConditionDto only(ParkName region, String companion, DurationType durationType,
			TransportType transport, WalkLevel walk, String food, String style, RestLevel rest) {
		return new ExtractedConditionDto(region, companion, durationType, transport, walk, food, style, rest);
	}

	// ---- C. 정상

	@Test
	@DisplayName("AC-C1·L1·L2 칩만: 200, 18키, extractionFailed=false, 칩 반영 2값 외 15개는 호출 전 SES-03 응답과 같고 DB 는 travel_style·rest_level 만 바뀐다. 호출 0회·event_log 0행")
	void chipsOnly() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertFullFormSession(guest.userId());
		JsonNode before = ApiJson.successData(getSession(guest.token(), sessionId), 200);
		Map<String, Object> rowBefore = sessionRow(sessionId);

		MvcResult result = postExtract(guest.token(), extractBody(sessionId, null, "PHOTO_FOCUS", "REST_OFTEN"));

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(ApiJson.keys(data)).hasSize(18).isEqualTo(ApiJson.contractKeys(REFINE_CONTRACT,
				"/responses/200/data"));
		assertThat(data.get("extractionFailed").booleanValue()).isFalse();
		assertThat(data.get("travelStyle").stringValue()).isEqualTo("사진 위주");
		assertThat(data.get("restLevel").stringValue()).isEqualTo("OFTEN");
		assertThat(without(data, "travelStyle", "restLevel", "extractionFailed"))
				.isEqualTo(without(before, "travelStyle", "restLevel"));
		Map<String, Object> rowAfter = sessionRow(sessionId);
		assertThat(rowAfter.get("travel_style")).isEqualTo("사진 위주");
		assertThat(rowAfter.get("rest_level")).isEqualTo("자주");
		assertThat(changedColumns(rowBefore, rowAfter)).containsExactlyInAnyOrder("travel_style", "rest_level");
		verifyNoInteractions(conditionExtraction);
		assertThat(conflictRows(sessionId)).isEmpty();
	}

	@Test
	@DisplayName("AC-C2·H3 칩 + 텍스트 + 추출 결과(companion, transport, restLevel): 응답·DB 에 채워지고 region 은 그대로, event_log 0행")
	void chipsAndTextFillEmptyFields() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSessionWith(guest.userId(), Map.of("region", "내장산"));
		givenExtraction(only(null, "부모님", null, TransportType.PRIVATE_CAR, null, null, null, RestLevel.OFTEN));

		MvcResult result = postExtract(guest.token(), extractBody(sessionId, USER_TEXT, "PHOTO_FOCUS"));

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(data.get("extractionFailed").booleanValue()).isFalse();
		assertThat(data.get("companion").stringValue()).isEqualTo("부모님");
		assertThat(data.get("transport").stringValue()).isEqualTo("PRIVATE_CAR");
		assertThat(data.get("restLevel").stringValue()).isEqualTo("OFTEN");
		assertThat(data.get("travelStyle").stringValue()).isEqualTo("사진 위주");
		assertThat(data.get("region").stringValue()).isEqualTo("NAEJANGSAN");
		Map<String, Object> row = sessionRow(sessionId);
		assertThat(row.get("companion")).isEqualTo("부모님");
		assertThat(row.get("transport")).isEqualTo("자차");
		assertThat(row.get("rest_level")).isEqualTo("자주");
		assertThat(row.get("travel_style")).isEqualTo("사진 위주");
		assertThat(row.get("region")).isEqualTo("내장산");
		assertThat(row.get("refine_text")).isEqualTo(USER_TEXT);
		assertThat(conflictRows(sessionId)).isEmpty();
	}

	@Test
	@DisplayName("AC-C3·F3·H3 폼 6필드가 모두 다른 추출 결과: 폼 값 불변, travelStyle·restLevel 만 채워지고 DB 변경 컬럼은 travel_style·rest_level·refine_text 뿐, 충돌 6행")
	void formValuesAreNeverOverwritten() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertFullFormSession(guest.userId());
		JsonNode before = ApiJson.successData(getSession(guest.token(), sessionId), 200);
		Map<String, Object> rowBefore = sessionRow(sessionId);
		givenExtraction(only(ParkName.DEOGYUSAN, "친구", DurationType.ONE_NIGHT, TransportType.PUBLIC_TRANSPORT,
				WalkLevel.HARD, "중식", "야경", RestLevel.OFTEN));

		MvcResult result = postExtract(guest.token(), extractBody(sessionId, USER_TEXT));

		JsonNode data = ApiJson.successData(result, 200);
		for (String formKey : List.of("region", "companion", "durationType", "transport", "maxWalkLevel",
				"foodPref")) {
			assertThat(data.get(formKey)).as(formKey).isEqualTo(before.get(formKey));
		}
		assertThat(data.get("travelStyle").stringValue()).isEqualTo("야경");
		assertThat(data.get("restLevel").stringValue()).isEqualTo("OFTEN");
		assertThat(without(data, "travelStyle", "restLevel", "extractionFailed"))
				.isEqualTo(without(before, "travelStyle", "restLevel"));
		Map<String, Object> rowAfter = sessionRow(sessionId);
		assertThat(changedColumns(rowBefore, rowAfter)).containsExactlyInAnyOrder("travel_style", "rest_level",
				"refine_text");
		List<Map<String, Object>> conflicts = conflictRows(sessionId);
		assertThat(fieldsOf(conflicts)).containsExactly("region", "companion", "durationType", "transport",
				"maxWalkLevel", "foodPref");
	}

	@Test
	@DisplayName("AC-C4 sessionId 만 보내면 200, 응답은 SES-03 응답 + extractionFailed=false, DB 행 불변, 호출 0회, event_log 0행")
	void emptyInputReturnsSessionAsIs() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertFullFormSession(guest.userId());
		JsonNode before = ApiJson.successData(getSession(guest.token(), sessionId), 200);
		Map<String, Object> rowBefore = sessionRow(sessionId);

		MvcResult result = postExtract(guest.token(), "{\"sessionId\":\"" + sessionId + "\"}");

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(without(data, "extractionFailed")).isEqualTo(before);
		assertThat(data.get("extractionFailed").booleanValue()).isFalse();
		assertThat(sessionRow(sessionId)).isEqualTo(rowBefore);
		verifyNoInteractions(conditionExtraction);
		assertThat(conflictRows(sessionId)).isEmpty();
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"{\"sessionId\":\"%s\",\"quickAnswers\":null}", "{\"sessionId\":\"%s\",\"quickAnswers\":[]}",
			"{\"sessionId\":\"%s\",\"userText\":null}", "{\"sessionId\":\"%s\",\"userText\":null,\"quickAnswers\":null}"})
	@DisplayName("AC-C5 quickAnswers 를 null·[] 로, userText 를 null 로 보내도 생략과 같은 결과다")
	void nullAndEmptyAreSameAsOmitted(String template) throws Exception {
		Caller guest = newGuest();
		String sessionId = insertFullFormSession(guest.userId());
		Map<String, Object> rowBefore = sessionRow(sessionId);

		MvcResult result = postExtract(guest.token(), template.formatted(sessionId));

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(data.get("extractionFailed").booleanValue()).isFalse();
		assertThat(sessionRow(sessionId)).isEqualTo(rowBefore);
		verifyNoInteractions(conditionExtraction);
	}

	@Test
	@DisplayName("AC-C6 body 의 userId·themeId 는 무시된다: 200, 세션 소유자와 theme_id 는 변하지 않는다")
	void unknownBodyFieldsAreIgnored() throws Exception {
		Caller owner = newGuest();
		Caller other = newGuest();
		String sessionId = insertFullFormSession(owner.userId());
		String body = "{\"sessionId\":\"" + sessionId + "\",\"userId\":\"" + other.userId()
				+ "\",\"themeId\":999,\"quickAnswers\":[\"PHOTO_FOCUS\"]}";

		MvcResult result = postExtract(owner.token(), body);

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(data.get("themeId").isNull()).isTrue();
		Map<String, Object> row = sessionRow(sessionId);
		assertThat(row.get("user_id")).isEqualTo(owner.userId());
		assertThat(row.get("theme_id")).isNull();
		assertThat(row.get("travel_style")).isEqualTo("사진 위주");
		ContractAssertions.assertNoLeak(result, other.userId());
	}

	@Test
	@DisplayName("AC-C7 [SKIP_TODAY] 만 보내면 200, DB 불변, 호출 0회")
	void skipTodayChangesNothing() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertFullFormSession(guest.userId());
		Map<String, Object> rowBefore = sessionRow(sessionId);

		MvcResult result = postExtract(guest.token(), extractBody(sessionId, null, "SKIP_TODAY"));

		ApiJson.successData(result, 200);
		assertThat(sessionRow(sessionId)).isEqualTo(rowBefore);
		verifyNoInteractions(conditionExtraction);
	}

	@Test
	@DisplayName("AC-C8 같은 세션에 여러 번: 칩 태그가 쌓이고 refine_text 는 마지막 비공백 입력으로 덮어쓴다")
	void cumulativeCalls() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertFullFormSession(guest.userId());
		givenExtraction(ExtractedConditionDto.empty());

		ApiJson.successData(postExtract(guest.token(), extractBody(sessionId, "A", "PHOTO_FOCUS")), 200);
		assertThat(sessionRow(sessionId).get("travel_style")).isEqualTo("사진 위주");
		assertThat(sessionRow(sessionId).get("refine_text")).isEqualTo("A");

		ApiJson.successData(postExtract(guest.token(), extractBody(sessionId, null, "QUIET_SCENERY")), 200);
		assertThat(sessionRow(sessionId).get("travel_style")).isEqualTo("사진 위주,경치는 한적");
		assertThat(sessionRow(sessionId).get("refine_text")).isEqualTo("A");

		ApiJson.successData(postExtract(guest.token(), extractBody(sessionId, "B")), 200);
		assertThat(sessionRow(sessionId).get("refine_text")).isEqualTo("B");
		assertThat(sessionRow(sessionId).get("travel_style")).isEqualTo("사진 위주,경치는 한적");
	}

	@Test
	@DisplayName("AC-C9 foodPref 칩은 폼 값(중식)을 덮어쓰지 않고 event_log 도 남기지 않는다. 비어 있으면 한식으로 채운다")
	void foodPrefChipDoesNotOverwriteForm() throws Exception {
		Caller guest = newGuest();
		String withFood = insertSessionWith(guest.userId(), Map.of("food_pref", "중식"));
		String withoutFood = insertSessionWith(guest.userId(), Map.of("region", "내장산"));

		JsonNode kept = ApiJson.successData(postExtract(guest.token(), extractBody(withFood, null, "LUNCH_KOREAN")), 200);
		JsonNode filled = ApiJson.successData(
				postExtract(guest.token(), extractBody(withoutFood, null, "LUNCH_KOREAN")), 200);

		assertThat(kept.get("foodPref").stringValue()).isEqualTo("중식");
		assertThat(sessionRow(withFood).get("food_pref")).isEqualTo("중식");
		assertThat(conflictRows(withFood)).isEmpty();
		assertThat(countEvents(withFood, "condition_conflict")).isZero();
		assertThat(filled.get("foodPref").stringValue()).isEqualTo("한식");
		assertThat(sessionRow(withoutFood).get("food_pref")).isEqualTo("한식");
	}

	@Test
	@DisplayName("AC-C10 DB 에 travel_style='사진 위주' 인 세션에 [PHOTO_FOCUS, PHOTO_FOCUS] 를 보내도 그대로다")
	void duplicateTagIsNotAppended() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSessionWith(guest.userId(), Map.of("travel_style", "사진 위주"));

		JsonNode data = ApiJson.successData(
				postExtract(guest.token(), extractBody(sessionId, null, "PHOTO_FOCUS", "PHOTO_FOCUS")), 200);

		assertThat(data.get("travelStyle").stringValue()).isEqualTo("사진 위주");
		assertThat(sessionRow(sessionId).get("travel_style")).isEqualTo("사진 위주");
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(booleans = {false, true})
	@DisplayName("AC-C11·K7 SES-01 로 저장한 08:00~18:00 은 SES-02(칩만 / 칩 + 텍스트 성공) 후에도 응답·DB 에서 같고 시각·좌표는 변하지 않는다")
	void localTimeSurvivesRefine(boolean withText) throws Exception {
		Caller guest = newGuest();
		Long themeId = newTheme();
		String sessionId = ApiJson.successData(postSession(guest.token(), contractCreateBody(themeId)), 201)
				.get("sessionId").stringValue();
		Map<String, Object> rowBefore = sessionRow(sessionId);
		givenExtraction(ExtractedConditionDto.empty());

		MvcResult result = postExtract(guest.token(),
				extractBody(sessionId, withText ? USER_TEXT : null, "PHOTO_FOCUS"));

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(data.get("availableTimeStart").stringValue()).isEqualTo("08:00");
		assertThat(data.get("availableTimeEnd").stringValue()).isEqualTo("18:00");
		assertThat(timeColumn(sessionId, "available_time_start")).isEqualTo("08:00");
		assertThat(timeColumn(sessionId, "available_time_end")).isEqualTo("18:00");
		Map<String, Object> rowAfter = sessionRow(sessionId);
		assertThat(rowAfter.get("available_time_start")).isEqualTo(rowBefore.get("available_time_start"));
		assertThat(rowAfter.get("available_time_end")).isEqualTo(rowBefore.get("available_time_end"));
		assertThat(rowAfter.get("departure_lat")).isEqualTo(rowBefore.get("departure_lat"));
		assertThat(rowAfter.get("departure_lng")).isEqualTo(rowBefore.get("departure_lng"));
		assertThat(data.get("departureLat").doubleValue()).isEqualTo(35.847);
	}

	@Test
	@DisplayName("AC-C12 userText \"  가나다 \" 는 원문 그대로 refine_text 에 저장되고 응답에 refineText 키는 없다")
	void refineTextIsStoredRaw() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertFullFormSession(guest.userId());
		givenExtraction(ExtractedConditionDto.empty());

		MvcResult result = postExtract(guest.token(), extractBody(sessionId, "  가나다 "));

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(sessionRow(sessionId).get("refine_text")).isEqualTo("  가나다 ");
		assertThat(data.has("refineText")).isFalse();
		verify(conditionExtraction, times(1)).extract(eq("  가나다 "), any());
	}

	// ---- D. 호출 규칙

	@ParameterizedTest(name = "[{index}] userText={0}")
	@ValueSource(strings = {"<absent>", "<null>", "", "   ", "\n\t"})
	@DisplayName("AC-D1 userText 를 생략·null·빈·공백으로 보내면 칩이 있든 없든 ConditionExtraction 호출은 0회다")
	void blankUserTextNeverCallsExtraction(String mode) throws Exception {
		Caller guest = newGuest();
		String withChips = insertFullFormSession(guest.userId());
		String withoutChips = insertFullFormSession(guest.userId());

		ApiJson.successData(postExtract(guest.token(), bodyWithUserText(withChips, mode, "PHOTO_FOCUS")), 200);
		ApiJson.successData(postExtract(guest.token(), bodyWithUserText(withoutChips, mode)), 200);

		verifyNoInteractions(conditionExtraction);
		assertThat(sessionRow(withChips).get("travel_style")).isEqualTo("사진 위주");
		assertThat(sessionRow(withoutChips).get("travel_style")).isNull();
		assertThat(sessionRow(withChips).get("refine_text")).isNull();
	}

	private static String bodyWithUserText(String sessionId, String mode, String... chips) {
		ObjectNode body = (ObjectNode) JSON.readTree(extractBody(sessionId, null, chips));
		switch (mode) {
			case "<absent>" -> {
			}
			case "<null>" -> body.putNull("userText");
			default -> body.put("userText", mode);
		}
		return body.toString();
	}

	@Test
	@DisplayName("AC-D2·D3 userText 가 있으면 extract 는 정확히 1회, 첫 인자는 원문, alreadyInput 은 칩 반영 후 조건이고 interpretReplan 은 호출되지 않는다")
	void alreadyInputIsConditionAfterChips() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSessionWith(guest.userId(),
				Map.of("region", "내장산", "companion", "부모님", "food_pref", "한식"));
		givenExtraction(ExtractedConditionDto.empty());
		String rawText = "  " + USER_TEXT + " ";

		ApiJson.successData(postExtract(guest.token(), extractBody(sessionId, rawText, "PHOTO_FOCUS", "REST_OFTEN")),
				200);

		ArgumentCaptor<ExtractedConditionDto> alreadyInput = ArgumentCaptor.forClass(ExtractedConditionDto.class);
		verify(conditionExtraction, times(1)).extract(eq(rawText), alreadyInput.capture());
		verify(conditionExtraction, never()).interpretReplan(any());
		assertThat(alreadyInput.getValue()).isEqualTo(only(ParkName.NAEJANGSAN, "부모님", null, null, null, "한식",
				"사진 위주", RestLevel.OFTEN));
	}

	@Test
	@DisplayName("AC-D3 빈 세션 + 칩 없음 + 텍스트면 alreadyInput 은 non-null 이고 empty() 와 equals")
	void alreadyInputIsEmptyForEmptySession() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSessionWith(guest.userId(), Map.of());
		givenExtraction(ExtractedConditionDto.empty());

		ApiJson.successData(postExtract(guest.token(), extractBody(sessionId, USER_TEXT)), 200);

		ArgumentCaptor<ExtractedConditionDto> alreadyInput = ArgumentCaptor.forClass(ExtractedConditionDto.class);
		verify(conditionExtraction, times(1)).extract(eq(USER_TEXT), alreadyInput.capture());
		assertThat(alreadyInput.getValue()).isNotNull().isEqualTo(ExtractedConditionDto.empty());
	}

	@ParameterizedTest(name = "[{index}] 칩={0}")
	@ValueSource(strings = {"SKIP_TODAY", "<none>"})
	@DisplayName("AC-D4 [SKIP_TODAY] 또는 [] + userText 이면 alreadyInput 은 폼 값 그대로다")
	void alreadyInputKeepsFormValuesWhenChipsHaveNoEffect(String chip) throws Exception {
		Caller guest = newGuest();
		String sessionId = insertFullFormSession(guest.userId());
		givenExtraction(ExtractedConditionDto.empty());

		String body = chip.equals("<none>") ? extractBody(sessionId, USER_TEXT) : extractBody(sessionId, USER_TEXT, chip);
		ApiJson.successData(postExtract(guest.token(), body), 200);

		ArgumentCaptor<ExtractedConditionDto> alreadyInput = ArgumentCaptor.forClass(ExtractedConditionDto.class);
		verify(conditionExtraction, times(1)).extract(eq(USER_TEXT), alreadyInput.capture());
		assertThat(alreadyInput.getValue()).isEqualTo(only(ParkName.NAEJANGSAN, "부모님", DurationType.DAY_TRIP,
				TransportType.PRIVATE_CAR, WalkLevel.NORMAL, "한식", null, null));
	}

	@Test
	@DisplayName("AC-D6 extract 가 empty() 를 돌려주면 200, extractionFailed=false, DB 변화는 tx1 반영분뿐, event_log 0행")
	void emptyExtractionResultChangesOnlyTx1Values() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertFullFormSession(guest.userId());
		Map<String, Object> rowBefore = sessionRow(sessionId);
		givenExtraction(ExtractedConditionDto.empty());

		MvcResult result = postExtract(guest.token(), extractBody(sessionId, USER_TEXT, "PHOTO_FOCUS"));

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(data.get("extractionFailed").booleanValue()).isFalse();
		assertThat(changedColumns(rowBefore, sessionRow(sessionId))).containsExactlyInAnyOrder("travel_style",
				"refine_text");
		assertThat(conflictRows(sessionId)).isEmpty();
	}

	// ---- E. LLM 실패

	private void givenExtractionFailure(String mode) {
		switch (mode) {
			case "LLM_CALL_FAILED" -> given(conditionExtraction.extract(any(), any()))
					.willThrow(new BusinessException(ErrorCode.LLM_CALL_FAILED, SECRET_DETAIL));
			case "ILLEGAL_STATE" -> given(conditionExtraction.extract(any(), any()))
					.willThrow(new IllegalStateException(SECRET_DETAIL));
			case "RUNTIME_TIMEOUT" -> given(conditionExtraction.extract(any(), any()))
					.willThrow(new RuntimeException("timeout " + SECRET_DETAIL));
			default -> given(conditionExtraction.extract(any(), any())).willReturn(null);
		}
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"LLM_CALL_FAILED", "ILLEGAL_STATE", "RUNTIME_TIMEOUT", "NULL_RETURN"})
	@DisplayName("AC-E1~E4 LLM 이 예외를 던지거나 null 을 돌려줘도 200 + extractionFailed=true, 칩·refine_text 는 저장되고 event_log 0행, 응답에 메시지·userText 없음")
	void llmFailureStillSucceedsWithSavedChips(String mode) throws Exception {
		Caller guest = newGuest();
		String sessionId = insertFullFormSession(guest.userId());
		givenExtractionFailure(mode);

		MvcResult result = postExtract(guest.token(), extractBody(sessionId, USER_TEXT, "PHOTO_FOCUS"));

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(data.get("extractionFailed").booleanValue()).isTrue();
		assertThat(data.get("travelStyle").stringValue()).isEqualTo("사진 위주");
		Map<String, Object> row = sessionRow(sessionId);
		assertThat(row.get("travel_style")).isEqualTo("사진 위주");
		assertThat(row.get("refine_text")).isEqualTo(USER_TEXT);
		assertThat(conflictRows(sessionId)).isEmpty();
		assertThat(ApiJson.bodyText(result)).doesNotContain(SECRET_DETAIL).doesNotContain(USER_TEXT);
		ContractAssertions.assertNoLeak(result, guest.token(), guest.userId());
		verify(conditionExtraction, times(1)).extract(eq(USER_TEXT), any());
	}

	@Test
	@DisplayName("AC-E5 실패 직후 같은 요청을 정상 결과로 다시 보내면 extractionFailed=false 이고 값이 반영된다(무상태)")
	void retryAfterFailureSucceeds() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSessionWith(guest.userId(), Map.of("region", "내장산"));
		given(conditionExtraction.extract(any(), any())).willThrow(new BusinessException(ErrorCode.LLM_CALL_FAILED))
				.willReturn(only(null, "친구", null, null, null, null, null, null));
		String body = extractBody(sessionId, USER_TEXT, "PHOTO_FOCUS");

		JsonNode first = ApiJson.successData(postExtract(guest.token(), body), 200);
		JsonNode second = ApiJson.successData(postExtract(guest.token(), body), 200);

		assertThat(first.get("extractionFailed").booleanValue()).isTrue();
		assertThat(first.get("companion").isNull()).isTrue();
		assertThat(second.get("extractionFailed").booleanValue()).isFalse();
		assertThat(second.get("companion").stringValue()).isEqualTo("친구");
		assertThat(sessionRow(sessionId).get("companion")).isEqualTo("친구");
	}

	// ---- H. 트랜잭션 경계

	@Test
	@DisplayName("AC-H1·H2·H3 extract 는 트랜잭션 밖에서 호출되고(별도 커넥션으로 tx1 반영분이 이미 보인다) 호출이 끝난 뒤 tx2 반영분(적용 값, event_log)이 DB 에 있다")
	void externalCallRunsOutsideTransactionAfterTx1Commit() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSessionWith(guest.userId(), Map.of("food_pref", "한식"));
		AtomicReference<Boolean> actualTransaction = new AtomicReference<>();
		AtomicReference<Boolean> synchronization = new AtomicReference<>();
		AtomicReference<Map<String, Object>> rowInsideCall = new AtomicReference<>();
		given(conditionExtraction.extract(any(), any())).willAnswer(invocation -> {
			actualTransaction.set(TransactionSynchronizationManager.isActualTransactionActive());
			synchronization.set(TransactionSynchronizationManager.isSynchronizationActive());
			rowInsideCall.set(sessionRow(sessionId));
			return only(null, "부모님", null, null, null, "중식", null, null);
		});

		MvcResult result = postExtract(guest.token(), extractBody(sessionId, USER_TEXT, "PHOTO_FOCUS"));

		ApiJson.successData(result, 200);
		assertThat(actualTransaction.get()).as("호출 시점 isActualTransactionActive").isFalse();
		assertThat(synchronization.get()).as("호출 시점 isSynchronizationActive").isFalse();
		assertThat(rowInsideCall.get()).isNotNull();
		assertThat(rowInsideCall.get().get("travel_style")).as("tx1 커밋 가시성").isEqualTo("사진 위주");
		assertThat(rowInsideCall.get().get("refine_text")).isEqualTo(USER_TEXT);
		assertThat(rowInsideCall.get().get("companion")).as("tx2 는 아직 일어나지 않았다").isNull();
		Map<String, Object> rowAfter = sessionRow(sessionId);
		assertThat(rowAfter.get("companion")).isEqualTo("부모님");
		assertThat(rowAfter.get("food_pref")).isEqualTo("한식");
		assertThat(conflictRows(sessionId)).hasSize(1);
	}

	// ---- L. 계약 값 비교

	private String createContractSession(Caller guest) throws Exception {
		Long themeId = newTheme();
		return ApiJson.successData(postSession(guest.token(), contractCreateBody(themeId)), 201).get("sessionId")
				.stringValue();
	}

	@Test
	@DisplayName("AC-L2·L3 계약 시나리오(SES-01 계약 body → 칩 PHOTO_FOCUS + userText, restLevel=OFTEN 추출): data 가 /responses/200/data 와 값까지 같다")
	void matchesRefineContract() throws Exception {
		Caller guest = newGuest();
		String sessionId = createContractSession(guest);
		givenExtraction(only(null, null, null, null, null, null, null, RestLevel.OFTEN));
		String contractText = contractNode(REFINE_CONTRACT, "/request/body/userText").stringValue();

		MvcResult result = postExtract(guest.token(), extractBody(sessionId, contractText, "PHOTO_FOCUS"));

		JsonNode data = ApiJson.successData(result, 200);
		JsonNode contract = contractNode(REFINE_CONTRACT, "/responses/200/data");
		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.keys(contract));
		assertThat(without(data, "sessionId", "themeId")).isEqualTo(without(contract, "sessionId", "themeId"));
		assertThat(data.get("sessionId").stringValue()).isEqualTo(sessionId);
		ContractAssertions.assertNoLeak(result, guest.token(), guest.userId());
	}

	@Test
	@DisplayName("AC-L2·L3·E1 계약 시나리오(extract 가 BusinessException(LLM_CALL_FAILED)): data 가 /responses/200ExtractionFailed/data 와 값까지 같다")
	void matchesRefineExtractionFailedContract() throws Exception {
		Caller guest = newGuest();
		String sessionId = createContractSession(guest);
		givenExtractionFailure("LLM_CALL_FAILED");
		String contractText = contractNode(REFINE_CONTRACT, "/request/body/userText").stringValue();

		MvcResult result = postExtract(guest.token(), extractBody(sessionId, contractText, "PHOTO_FOCUS"));

		JsonNode data = ApiJson.successData(result, 200);
		JsonNode contract = contractNode(REFINE_CONTRACT, "/responses/200ExtractionFailed/data");
		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.keys(contract));
		assertThat(without(data, "sessionId", "themeId")).isEqualTo(without(contract, "sessionId", "themeId"));
	}

	@Test
	@DisplayName("AC-L1 성공 응답의 최상위 키는 success·data·error 이고 SES-02 가 SES-01·SES-03 응답(17키)을 바꾸지 않는다(AC-L7)")
	void sessionResponsesStaySeventeenKeys() throws Exception {
		Caller guest = newGuest();
		String sessionId = createContractSession(guest);

		ApiJson.successData(postExtract(guest.token(), extractBody(sessionId, null, "PHOTO_FOCUS")), 200);
		JsonNode afterRefine = ApiJson.successData(getSession(guest.token(), sessionId), 200);

		assertThat(ApiJson.keys(afterRefine)).hasSize(17).doesNotContain("extractionFailed");
		assertThat(afterRefine.get("travelStyle").stringValue()).isEqualTo("사진 위주");
		assertThat(ApiJson.keys(afterRefine)).doesNotContain("refineText");
	}
}
