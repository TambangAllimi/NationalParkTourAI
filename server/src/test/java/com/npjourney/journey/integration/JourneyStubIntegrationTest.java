package com.npjourney.journey.integration;

import static com.npjourney.session.support.SessionFixtures.JOURNEY_CONTRACT;
import static com.npjourney.session.support.SessionFixtures.contractNode;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.session.integration.SessionIntegrationTestSupport;
import com.npjourney.session.support.ContractAssertions;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

@DisplayName("JRN-01 스텁 (통합: 실제 Security·PostgreSQL)")
class JourneyStubIntegrationTest extends SessionIntegrationTestSupport {

	private static final String CONTRACT_DATA = "/responses/201/data";

	private int countJourneysOfSession(String sessionId) {
		Integer count = jdbc.queryForObject("select count(*) from journey where session_id = ?", Integer.class,
				sessionId);
		return count == null ? 0 : count;
	}

	@Test
	@DisplayName("AC-F1·H1·H2 본인 세션으로 POST → 201, data 가 계약 journey.stub.json 과 JSON 값까지 같다(+09:00)")
	void returnsContractStub() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSession(guest.userId(), "내장산");

		MvcResult result = postJourney(guest.token(), journeyBody(sessionId));

		JsonNode data = ApiJson.successData(result, 201);
		assertThat(data).isEqualTo(contractNode(JOURNEY_CONTRACT, CONTRACT_DATA));
		assertThat(data.get("createdAt").stringValue()).isEqualTo("2026-10-08T09:00:00+09:00");
		assertThat(data.get("items").get(0).get("arrivalTime").stringValue()).isEqualTo("2026-10-17T09:10:00+09:00");
		ContractAssertions.assertNoLeak(result, guest.token(), guest.userId());
	}

	@Test
	@DisplayName("AC-F2 키 집합이 계약과 같다(data·items·origin·timing·segments·mapRoute), null 값 키도 존재한다")
	void matchesContractShape() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSession(guest.userId(), "내장산");

		JsonNode data = ApiJson.successData(postJourney(guest.token(), journeyBody(sessionId)), 201);

		ContractAssertions.assertSameShape(data, contractNode(JOURNEY_CONTRACT, CONTRACT_DATA), "data");
		assertThat(data.has("memo")).isTrue();
		assertThat(data.get("memo").isNull()).isTrue();
		assertThat(data.get("items").get(1).get("sourceUrl").isNull()).isTrue();
		assertThat(data.get("items").get(2).get("travelTimeToNextMin").isNull()).isTrue();
	}

	@Test
	@DisplayName("AC-F3 reasonStatus=DONE, status=PLANNING, items 3개(seqNo 1·2·3), INITIAL·미완료, 추천 이유 있음")
	void followsValueRules() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSession(guest.userId(), "내장산");

		JsonNode data = ApiJson.successData(postJourney(guest.token(), journeyBody(sessionId)), 201);

		assertThat(data.get("reasonStatus").stringValue()).isEqualTo("DONE");
		assertThat(data.get("status").stringValue()).isEqualTo("PLANNING");
		JsonNode items = data.get("items");
		assertThat(items.size()).isEqualTo(3);
		for (int i = 0; i < items.size(); i++) {
			JsonNode item = items.get(i);
			assertThat(item.get("seqNo").intValue()).isEqualTo(i + 1);
			assertThat(item.get("addedVia").stringValue()).isEqualTo("INITIAL");
			assertThat(item.get("completed").booleanValue()).isFalse();
			assertThat(item.get("recommendReason").stringValue()).isNotBlank();
		}
	}

	@Test
	@DisplayName("AC-F5 DB 미저장: journey·journey_item 행 수 그대로, 그 세션의 journey 0건, session_condition 행 불변")
	void doesNotPersistAnything() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSession(guest.userId(), "내장산");
		int journeysBefore = countRows("journey");
		int itemsBefore = countRows("journey_item");
		Map<String, Object> sessionBefore = sessionRow(sessionId);

		ApiJson.successData(postJourney(guest.token(), journeyBody(sessionId)), 201);

		assertThat(countRows("journey")).isEqualTo(journeysBefore);
		assertThat(countRows("journey_item")).isEqualTo(itemsBefore);
		assertThat(countJourneysOfSession(sessionId)).isZero();
		assertThat(sessionRow(sessionId)).isEqualTo(sessionBefore);
	}

	@Test
	@DisplayName("AC-F6 SES-01 {} 로 만든 빈 세션도 201 이고 같은 고정 data 다")
	void emptySessionGetsSameStub() throws Exception {
		Caller guest = newGuest();
		String sessionId = ApiJson.successData(postSession(guest.token(), "{}"), 201).get("sessionId")
				.stringValue();

		JsonNode data = ApiJson.successData(postJourney(guest.token(), journeyBody(sessionId)), 201);

		assertThat(data).isEqualTo(contractNode(JOURNEY_CONTRACT, CONTRACT_DATA));
	}

	@Test
	@DisplayName("AC-F6 권역이 비었거나 DEOGYUSAN 인 세션도 같은 내장산 data 다 (스텁은 조건을 반영하지 않음)")
	void ignoresSessionConditions() throws Exception {
		Caller guest = newGuest();
		String emptySession = insertSession(guest.userId(), null);
		String deogyusanSession = insertSession(guest.userId(), "덕유산");

		JsonNode fromEmpty = ApiJson.successData(postJourney(guest.token(), journeyBody(emptySession)), 201);
		JsonNode fromDeogyusan = ApiJson.successData(postJourney(guest.token(), journeyBody(deogyusanSession)), 201);

		assertThat(fromEmpty).isEqualTo(contractNode(JOURNEY_CONTRACT, CONTRACT_DATA));
		assertThat(fromDeogyusan).isEqualTo(fromEmpty);
		assertThat(fromDeogyusan.get("region").stringValue()).isEqualTo("NAEJANGSAN");
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"{}", "{\"sessionId\":null}", "{\"sessionId\":\"\"}", "{\"sessionId\":\"   \"}"})
	@DisplayName("AC-F7·H3 sessionId 누락·빈 값 → 400 INVALID_REQUEST, 메시지에 sessionId")
	void rejectsMissingSessionId(String body) throws Exception {
		Caller guest = newGuest();

		JsonNode error = ApiJson.error(postJourney(guest.token(), body), ErrorCode.INVALID_REQUEST);

		assertThat(error.get("message").stringValue()).contains("sessionId");
	}

	@Test
	@DisplayName("AC-F8·H3 없는 sessionId → 404 SESSION_NOT_FOUND (계약 메시지), journey 행 미생성")
	void missingSessionIsNotFound() throws Exception {
		Caller guest = newGuest();
		String missing = UUID.randomUUID().toString();
		int journeysBefore = countRows("journey");

		MvcResult result = postJourney(guest.token(), journeyBody(missing));

		ContractAssertions.assertContractError(result, ErrorCode.SESSION_NOT_FOUND, JOURNEY_CONTRACT,
				"/responses/404");
		assertThat(countRows("journey")).isEqualTo(journeysBefore);
	}

	@Test
	@DisplayName("AC-F9·E6·H3 B 토큰 + A 의 sessionId → 403 FORBIDDEN, data=null(스텁 일정이 본문에 없다)")
	void otherUsersSessionIsForbidden() throws Exception {
		Caller owner = newGuest();
		Caller intruder = newGuest();
		String sessionId = insertSession(owner.userId(), "내장산");

		MvcResult result = postJourney(intruder.token(), journeyBody(sessionId));

		ContractAssertions.assertContractError(result, ErrorCode.FORBIDDEN, JOURNEY_CONTRACT, "/responses/403");
		ContractAssertions.assertNoLeak(result, "일주문", owner.userId(), intruder.token());
	}

	@Test
	@DisplayName("AC-F9 소유자가 NULL 인 세션도 403 FORBIDDEN")
	void orphanSessionIsForbidden() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSession(null, "내장산");

		ApiJson.errorWithDefaultMessage(postJourney(guest.token(), journeyBody(sessionId)), ErrorCode.FORBIDDEN);
	}

	@Test
	@DisplayName("AC-E1·H3 토큰 없이 POST → 401 (계약 401), WWW-Authenticate: Bearer")
	void withoutTokenIsUnauthorized() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSession(owner.userId(), "내장산");

		MvcResult result = postJourney(null, journeyBody(sessionId));

		ContractAssertions.assertContractError(result, ErrorCode.UNAUTHORIZED, JOURNEY_CONTRACT, "/responses/401");
		assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
	}

	@Test
	@DisplayName("AC-E4 토큰 없음 + sessionId 누락 → 401")
	void unauthorizedBeforeValidation() throws Exception {
		ApiJson.errorWithDefaultMessage(postJourney(null, "{}"), ErrorCode.UNAUTHORIZED);
	}

	@Test
	@DisplayName("AC-E7 게스트 시절 세션으로 승격 후 새 회원 토큰 JRN-01 → 201")
	void journeyAfterUpgrade() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSession(guest.userId(), "내장산");

		Caller member = upgrade(guest);

		ApiJson.successData(postJourney(member.token(), journeyBody(sessionId)), 201);
	}
}
