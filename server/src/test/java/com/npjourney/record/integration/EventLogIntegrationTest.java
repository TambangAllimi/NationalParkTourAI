package com.npjourney.record.integration;

import static java.nio.charset.StandardCharsets.UTF_8;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.integration.JourneyDbFixtures;
import com.npjourney.journey.integration.JourneyDbFixtures.JourneySpec;
import com.npjourney.session.integration.SessionIntegrationTestSupport;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * EVT-01 POST /api/v1/events 통합 테스트(AC-EV-A·B·C·E1). 실제 Security·JWT·PostgreSQL(Testcontainers)·Flyway 스키마.
 * 테스트마다 새 사용자를 만들고, event_log 는 요청 사용자 기준으로만 세어 다른 테스트의 비동기 기록과 섞이지 않게 한다.
 */
@DisplayName("EVT-01 행동 이벤트 기록 (통합: 실제 Security·JWT, Testcontainers PostgreSQL)")
class EventLogIntegrationTest extends SessionIntegrationTestSupport {

	private static final String EVENTS_URL = "/api/v1/events";
	private static final String CONTRACT = "event.create.json";
	private static final int MAX_PAYLOAD_BYTES = 4096;
	private static final String PAYLOAD_ENVELOPE = "{\"memo\":\"\"}";
	private static final String KOREAN = "한글기록";

	private record EventRow(String userId, String sessionId, UUID journeyId, String eventType, String payload) {
	}

	/** 사용자·본인 세션·본인 Journey 한 묶음. */
	private record Owner(Caller caller, String sessionId, UUID journeyId) {
	}

	// ---- 도우미 ----

	private Owner ownerOf(Caller caller) {
		String sessionId = insertSession(caller.userId(), null);
		UUID journeyId = new JourneyDbFixtures(jdbc).insertJourney(JourneySpec.of(caller.userId())
				.withSessionId(sessionId));
		return new Owner(caller, sessionId, journeyId);
	}

	private MvcResult postEvent(String tokenOrNull, String body) throws Exception {
		return mockMvc.perform(withToken(post(EVENTS_URL), tokenOrNull).contentType(MediaType.APPLICATION_JSON)
				.content(body)).andReturn();
	}

	private static String body(String eventType, String sessionIdOrNull, String journeyIdOrNull, String payloadOrNull) {
		StringBuilder json = new StringBuilder("{\"eventType\":").append(quoted(eventType));
		if (sessionIdOrNull != null) {
			json.append(",\"sessionId\":").append(quoted(sessionIdOrNull));
		}
		if (journeyIdOrNull != null) {
			json.append(",\"journeyId\":").append(quoted(journeyIdOrNull));
		}
		if (payloadOrNull != null) {
			json.append(",\"payload\":").append(payloadOrNull);
		}
		return json.append('}').toString();
	}

	private static String quoted(String value) {
		return value == null ? "null" : "\"" + value + "\"";
	}

	/** 압축 직렬화가 정확히 byteSize 바이트(UTF-8)인 객체 payload. 한글(3바이트)을 포함한다. */
	private static String payloadOfBytes(int byteSize) {
		int fixed = PAYLOAD_ENVELOPE.getBytes(UTF_8).length + KOREAN.getBytes(UTF_8).length;
		String payload = "{\"memo\":\"" + KOREAN + "a".repeat(byteSize - fixed) + "\"}";
		assertThat(ApiJson.parse(payload).toString().getBytes(UTF_8)).as("payload 전제 크기").hasSize(byteSize);
		return payload;
	}

	private List<EventRow> eventRowsOf(String userId) {
		return jdbc.query("select user_id, session_id, journey_id, event_type, payload::text as payload "
				+ "from event_log where user_id = ? order by event_id", (rs, n) -> new EventRow(rs.getString(1),
						rs.getString(2), rs.getObject(3, UUID.class), rs.getString(4), rs.getString(5)), userId);
	}

	private int eventCountOf(String userId) {
		Integer count = jdbc.queryForObject("select count(*) from event_log where user_id = ?", Integer.class,
				userId);
		return count == null ? 0 : count;
	}

	private static void assertCreatedWithNullData(MvcResult result) {
		JsonNode data = ApiJson.successData(result, 201);
		assertThat(data.isNull()).as("data 는 null").isTrue();
	}

	private static void assertBadRequestStartingWith(MvcResult result, String messagePrefix) {
		JsonNode error = ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertThat(error.get("message").stringValue()).startsWith(messagePrefix);
	}

	// ---- A. 정상 기록 ----

	@Test
	@DisplayName("AC-EV-A1 회원 토큰·본인 sessionId·journeyId·payload → 201 data=null, event_log 1행이 요청과 같다")
	void memberRecordsEventWithAllFields() throws Exception {
		Owner owner = ownerOf(upgrade(newGuest()));
		String payload = "{\"poiId\":1234,\"category\":\"FOOD\"}";

		MvcResult result = postEvent(owner.caller().token(), body("local_poi_viewed", owner.sessionId(),
				owner.journeyId().toString(), payload));

		assertCreatedWithNullData(result);
		List<EventRow> rows = eventRowsOf(owner.caller().userId());
		assertThat(rows).hasSize(1);
		EventRow row = rows.get(0);
		assertThat(row.userId()).isEqualTo(owner.caller().userId());
		assertThat(row.sessionId()).isEqualTo(owner.sessionId());
		assertThat(row.journeyId()).isEqualTo(owner.journeyId());
		assertThat(row.eventType()).isEqualTo("local_poi_viewed");
		assertThat(ApiJson.parse(row.payload())).isEqualTo(ApiJson.parse(payload));
	}

	@Test
	@DisplayName("AC-EV-A2 게스트 토큰으로도 201 이고 user_id 는 게스트 id 다")
	void guestRecordsEvent() throws Exception {
		Owner owner = ownerOf(newGuest());

		MvcResult result = postEvent(owner.caller().token(), body("journey_saved", owner.sessionId(),
				owner.journeyId().toString(), "{\"journeyId\":\"" + owner.journeyId() + "\"}"));

		assertCreatedWithNullData(result);
		assertThat(eventRowsOf(owner.caller().userId())).singleElement()
				.satisfies(row -> assertThat(row.userId()).isEqualTo(owner.caller().userId()));
	}

	@Test
	@DisplayName("AC-EV-A3 sessionId·journeyId·payload 를 모두 생략하면 201 이고 세 컬럼이 null 이다")
	void optionalFieldsMayBeOmitted() throws Exception {
		Caller caller = newGuest();

		MvcResult result = postEvent(caller.token(), body("replan_requested", null, null, null));

		assertCreatedWithNullData(result);
		assertThat(eventRowsOf(caller.userId())).singleElement().satisfies(row -> {
			assertThat(row.sessionId()).isNull();
			assertThat(row.journeyId()).isNull();
			assertThat(row.payload()).isNull();
		});
	}

	@ParameterizedTest(name = "AC-EV-A4 허용 이벤트 {0} → 201")
	@ValueSource(strings = {"journey_saved", "local_poi_viewed", "replan_requested", "story_rated"})
	@DisplayName("AC-EV-A4 화면이 보낼 수 있는 4종은 각각 201 이고 event_type 이 그대로 저장된다")
	void allowedEventTypesAreRecorded(String eventType) throws Exception {
		Caller caller = newGuest();

		MvcResult result = postEvent(caller.token(), body(eventType, null, null, "{}"));

		assertCreatedWithNullData(result);
		assertThat(eventRowsOf(caller.userId())).extracting(EventRow::eventType).containsExactly(eventType);
	}

	@Test
	@DisplayName("AC-EV-A5 payload 가 JSON null 이면 201 이고 payload 컬럼은 null 이다")
	void jsonNullPayloadIsStoredAsNull() throws Exception {
		Caller caller = newGuest();

		MvcResult result = postEvent(caller.token(), body("story_rated", null, null, "null"));

		assertCreatedWithNullData(result);
		assertThat(eventRowsOf(caller.userId())).singleElement()
				.satisfies(row -> assertThat(row.payload()).isNull());
	}

	@Test
	@DisplayName("AC-EV-A6 payload 가 정확히 4096 바이트(한글 포함 UTF-8)면 201 이다")
	void payloadAtTheLimitIsAccepted() throws Exception {
		Caller caller = newGuest();
		String payload = payloadOfBytes(MAX_PAYLOAD_BYTES);

		MvcResult result = postEvent(caller.token(), body("story_rated", null, null, payload));

		assertCreatedWithNullData(result);
		assertThat(eventRowsOf(caller.userId())).singleElement()
				.satisfies(row -> assertThat(ApiJson.parse(row.payload())).isEqualTo(ApiJson.parse(payload)));
	}

	// ---- B. 검증 실패(저장 0건) ----

	@ParameterizedTest(name = "AC-EV-B1 body={0}")
	@ValueSource(strings = {"{}", "{\"eventType\":null}"})
	@DisplayName("AC-EV-B1 eventType 누락·null → 400 INVALID_REQUEST, 메시지 'eventType: 필수 입력입니다.', 저장 0건")
	void missingEventTypeIsRejected(String requestBody) throws Exception {
		Caller caller = newGuest();

		MvcResult result = postEvent(caller.token(), requestBody);

		assertBadRequestStartingWith(result, "eventType: 필수 입력입니다.");
		assertThat(eventCountOf(caller.userId())).isZero();
	}

	/** 빈 문자열·공백은 @NotBlank 와 @Pattern 이 함께 실패하고 필드 오류 순서가 정해져 있지 않아 포함 여부로 본다. */
	@ParameterizedTest(name = "AC-EV-B1 body={0}")
	@ValueSource(strings = {"{\"eventType\":\"\"}", "{\"eventType\":\"   \"}"})
	@DisplayName("AC-EV-B1 eventType 빈 문자열·공백 → 400 INVALID_REQUEST, 메시지에 'eventType: 필수 입력입니다.', 저장 0건")
	void blankEventTypeIsRejected(String requestBody) throws Exception {
		Caller caller = newGuest();

		MvcResult result = postEvent(caller.token(), requestBody);

		JsonNode error = ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertThat(error.get("message").stringValue()).contains("eventType: 필수 입력입니다.");
		assertThat(eventCountOf(caller.userId())).isZero();
	}

	@ParameterizedTest(name = "AC-EV-B2 eventType={0}")
	@ValueSource(strings = {"llm_call", "condition_conflict", "journey_completed", "journey_item_removed",
			"JOURNEY_SAVED"})
	@DisplayName("AC-EV-B2 허용 목록 밖 eventType → 400, 메시지에 'eventType: 허용되지 않은 이벤트입니다.', 저장 0건")
	void unknownEventTypeIsRejected(String eventType) throws Exception {
		Caller caller = newGuest();

		MvcResult result = postEvent(caller.token(), body(eventType, null, null, null));

		JsonNode error = ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertThat(error.get("message").stringValue()).contains("eventType: 허용되지 않은 이벤트입니다.");
		assertThat(eventCountOf(caller.userId())).isZero();
	}

	@ParameterizedTest(name = "AC-EV-B3 payload={0}")
	@ValueSource(strings = {"[1,2]", "\"text\"", "42", "true"})
	@DisplayName("AC-EV-B3 payload 가 객체가 아니면(배열·문자열·숫자) 400 'payload: JSON 객체여야 합니다.', 저장 0건")
	void nonObjectPayloadIsRejected(String payload) throws Exception {
		Caller caller = newGuest();

		MvcResult result = postEvent(caller.token(), body("story_rated", null, null, payload));

		assertBadRequestStartingWith(result, "payload: JSON 객체여야 합니다.");
		assertThat(eventCountOf(caller.userId())).isZero();
	}

	@Test
	@DisplayName("AC-EV-B4 payload 가 4097 바이트면 400 'payload: 4KB 이하여야 합니다.', 저장 0건")
	void payloadOverTheLimitIsRejected() throws Exception {
		Caller caller = newGuest();

		MvcResult result = postEvent(caller.token(), body("story_rated", null, null,
				payloadOfBytes(MAX_PAYLOAD_BYTES + 1)));

		assertBadRequestStartingWith(result, "payload: 4KB 이하여야 합니다.");
		assertThat(eventCountOf(caller.userId())).isZero();
	}

	@Test
	@DisplayName("AC-EV-B5 journeyId 가 UUID 형식이 아니면 400 INVALID_REQUEST, 저장 0건")
	void malformedJourneyIdIsRejected() throws Exception {
		Caller caller = newGuest();

		MvcResult result = postEvent(caller.token(), body("journey_saved", null, "not-a-uuid", null));

		ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertThat(eventCountOf(caller.userId())).isZero();
	}

	// ---- C. 소유권(저장 0건) ----

	@Test
	@DisplayName("AC-EV-C1 없는 sessionId → 404 SESSION_NOT_FOUND, 저장 0건")
	void missingSessionIsNotFound() throws Exception {
		Caller caller = newGuest();

		MvcResult result = postEvent(caller.token(), body("local_poi_viewed", UUID.randomUUID().toString(), null,
				null));

		ApiJson.error(result, ErrorCode.SESSION_NOT_FOUND);
		assertThat(eventCountOf(caller.userId())).isZero();
	}

	@Test
	@DisplayName("AC-EV-C2 다른 사용자의 sessionId → 403 FORBIDDEN(기본 메시지), 저장 0건")
	void otherUsersSessionIsForbidden() throws Exception {
		Owner other = ownerOf(newGuest());
		Caller caller = newGuest();

		MvcResult result = postEvent(caller.token(), body("local_poi_viewed", other.sessionId(), null, null));

		ApiJson.errorWithDefaultMessage(result, ErrorCode.FORBIDDEN);
		assertThat(eventCountOf(caller.userId())).isZero();
		assertThat(eventCountOf(other.caller().userId())).isZero();
	}

	@Test
	@DisplayName("AC-EV-C3 없는 journeyId → 404 JOURNEY_NOT_FOUND, 저장 0건")
	void missingJourneyIsNotFound() throws Exception {
		Caller caller = newGuest();

		MvcResult result = postEvent(caller.token(), body("journey_saved", null, UUID.randomUUID().toString(),
				null));

		ApiJson.error(result, ErrorCode.JOURNEY_NOT_FOUND);
		assertThat(eventCountOf(caller.userId())).isZero();
	}

	@Test
	@DisplayName("AC-EV-C4 다른 사용자의 journeyId → 403 FORBIDDEN(기본 메시지), 저장 0건")
	void otherUsersJourneyIsForbidden() throws Exception {
		Owner other = ownerOf(newGuest());
		Caller caller = newGuest();

		MvcResult result = postEvent(caller.token(), body("journey_saved", null, other.journeyId().toString(),
				null));

		ApiJson.errorWithDefaultMessage(result, ErrorCode.FORBIDDEN);
		assertThat(eventCountOf(caller.userId())).isZero();
		assertThat(eventCountOf(other.caller().userId())).isZero();
	}

	@Test
	@DisplayName("AC-EV-C5 토큰이 없으면 401 UNAUTHORIZED 이고 event_log 전체 행 수가 그대로다")
	void withoutTokenIsUnauthorized() throws Exception {
		int before = countRows("event_log");

		MvcResult result = postEvent(null, body("journey_saved", null, null, null));

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		assertThat(countRows("event_log")).isEqualTo(before);
	}

	@Test
	@DisplayName("AC-EV-C6 payload 검사 실패와 없는 journeyId 가 같이 오면 payload 400 이 먼저다, 저장 0건")
	void payloadCheckComesBeforeJourneyLookup() throws Exception {
		Caller caller = newGuest();

		MvcResult result = postEvent(caller.token(), body("journey_saved", null, UUID.randomUUID().toString(),
				"[1]"));

		assertBadRequestStartingWith(result, "payload: JSON 객체여야 합니다.");
		assertThat(eventCountOf(caller.userId())).isZero();
	}

	// ---- E1. 계약 ----

	@Test
	@DisplayName("AC-EV-E1 201 응답 본문이 계약 responses.201 과 같다(키 집합·data=null)")
	void createdResponseMatchesContract() throws Exception {
		Caller caller = newGuest();

		MvcResult result = postEvent(caller.token(), body("journey_saved", null, null, null));

		assertThat(result.getResponse().getStatus()).as(ApiJson.bodyText(result)).isEqualTo(201);
		assertThat(ApiJson.body(result)).isEqualTo(ApiJson.contract(CONTRACT).at("/responses/201"));
	}

	@Test
	@DisplayName("AC-EV-E1 400 unknownEventType·payloadTooLarge 응답이 계약 예시와 같다(code·message)")
	void badRequestResponsesMatchContract() throws Exception {
		Caller caller = newGuest();
		Map<String, String> bodies = Map.of(
				"unknownEventType", body("llm_call", null, null, null),
				"payloadTooLarge", body("story_rated", null, null, payloadOfBytes(MAX_PAYLOAD_BYTES + 1)));

		for (Map.Entry<String, String> entry : bodies.entrySet()) {
			MvcResult result = postEvent(caller.token(), entry.getValue());

			assertThat(ApiJson.body(result)).as(entry.getKey())
					.isEqualTo(ApiJson.contract(CONTRACT).at("/responses/400/" + entry.getKey()));
		}
	}
}
