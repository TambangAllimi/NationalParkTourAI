package com.npjourney.session.integration;

import static com.npjourney.session.support.SessionFixtures.CREATE_CONTRACT;
import static com.npjourney.session.support.SessionFixtures.GET_CONTRACT;
import static com.npjourney.session.support.SessionFixtures.contractCreateBody;
import static com.npjourney.session.support.SessionFixtures.contractNode;
import static com.npjourney.session.support.SessionFixtures.without;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.session.support.ContractAssertions;
import java.sql.Time;
import java.time.LocalTime;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

@DisplayName("SES-01·SES-03 (통합: 실제 Security·PostgreSQL·Flyway)")
class SessionApiIntegrationTest extends SessionIntegrationTestSupport {

	private static final String[] FORM_COLUMNS = {"theme_id", "region", "purpose", "companion", "food_pref", "date",
			"duration_type", "departure_point", "departure_lat", "departure_lng", "available_time_start",
			"available_time_end", "transport", "max_walk_level", "travel_style", "rest_level", "refine_text"};

	private static LocalTime timeOf(Object column) {
		return ((Time) column).toLocalTime();
	}

	// ---- A. SES-01 정상

	@Test
	@DisplayName("AC-A1·A6·H1·H2 게스트 토큰 + 계약 body → 201, data 키·값(sessionId 제외)이 계약과 같고 HH:mm 이다")
	void createsSessionMatchingContract() throws Exception {
		Caller guest = newGuest();
		Long themeId = newTheme();

		MvcResult result = postSession(guest.token(), contractCreateBody(themeId));

		JsonNode data = ApiJson.successData(result, 201);
		JsonNode contract = contractNode(CREATE_CONTRACT, "/responses/201/data");
		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.keys(contract));
		assertThat(without(data, "sessionId", "themeId")).isEqualTo(without(contract, "sessionId", "themeId"));
		assertThat(data.get("themeId").longValue()).isEqualTo(themeId);
		assertThat(data.get("availableTimeStart").stringValue()).isEqualTo("08:00");
		assertThat(data.get("availableTimeEnd").stringValue()).isEqualTo("18:00");
		assertThat(data.get("date").stringValue()).isEqualTo("2026-10-17");
		assertThat(data.get("travelStyle").isNull()).isTrue();
		assertThat(data.get("restLevel").isNull()).isTrue();
		ContractAssertions.assertNoLeak(result, guest.token(), guest.userId());
	}

	@Test
	@DisplayName("AC-A2 sessionId 는 UUID 이고 두 번 호출하면 서로 다른 세션 2행이 생긴다")
	void issuesDistinctUuidSessions() throws Exception {
		Caller guest = newGuest();

		String first = ApiJson.successData(postSession(guest.token(), "{}"), 201).get("sessionId").stringValue();
		String second = ApiJson.successData(postSession(guest.token(), "{}"), 201).get("sessionId").stringValue();

		assertThatCode(() -> UUID.fromString(first)).doesNotThrowAnyException();
		assertThatCode(() -> UUID.fromString(second)).doesNotThrowAnyException();
		assertThat(first).isNotEqualTo(second);
		assertThat(countSessionsOf(guest.userId())).isEqualTo(2);
	}

	@Test
	@DisplayName("AC-A3 DB 행: user_id=토큰 sub, enum 은 한글 DB 값, 시각·좌표·theme_id 저장, 보완 값은 NULL")
	void storesRowWithDbValues() throws Exception {
		Caller guest = newGuest();
		Long themeId = newTheme();

		String sessionId = ApiJson.successData(postSession(guest.token(), contractCreateBody(themeId)), 201)
				.get("sessionId").stringValue();

		Map<String, Object> row = sessionRow(sessionId);
		assertThat(row).isNotNull();
		assertThat(row.get("user_id")).isEqualTo(JwtTestSupport.decode(guest.token()).getSubject());
		assertThat(row.get("region")).isEqualTo("내장산");
		assertThat(row.get("transport")).isEqualTo("자차");
		assertThat(row.get("duration_type")).isEqualTo("당일");
		assertThat(row.get("max_walk_level")).isEqualTo("보통");
		assertThat(timeOf(row.get("available_time_start"))).isEqualTo(LocalTime.of(8, 0));
		assertThat(row.get("departure_lat")).isEqualTo(35.847);
		assertThat(((Number) row.get("theme_id")).longValue()).isEqualTo(themeId);
		assertThat(row.get("travel_style")).isNull();
		assertThat(row.get("rest_level")).isNull();
		assertThat(row.get("refine_text")).isNull();
	}

	@Test
	@DisplayName("AC-A4 회원 토큰으로도 201 이고 소유자는 그 회원의 userId 다")
	void memberCanCreateSession() throws Exception {
		Caller member = upgrade(newGuest());

		String sessionId = ApiJson.successData(postSession(member.token(), "{}"), 201).get("sessionId")
				.stringValue();

		assertThat(sessionRow(sessionId).get("user_id")).isEqualTo(member.userId());
	}

	@Test
	@DisplayName("AC-A5 themeId 를 생략하면 201, data.themeId=null, DB theme_id NULL")
	void createsWithoutTheme() throws Exception {
		Caller guest = newGuest();

		JsonNode data = ApiJson.successData(postSession(guest.token(), contractCreateBody(null)), 201);

		assertThat(data.get("themeId").isNull()).isTrue();
		assertThat(sessionRow(data.get("sessionId").stringValue()).get("theme_id")).isNull();
	}

	@Test
	@DisplayName("AC-A5 themeId 를 null 로 보내도 201, data.themeId=null")
	void createsWithNullTheme() throws Exception {
		Caller guest = newGuest();

		JsonNode data = ApiJson.successData(postSession(guest.token(), "{\"themeId\":null,\"region\":\"DEOGYUSAN\"}"),
				201);

		assertThat(data.get("themeId").isNull()).isTrue();
		assertThat(data.get("region").stringValue()).isEqualTo("DEOGYUSAN");
	}

	// ---- B. 검증

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"{\"region\":\"JIRISAN\"}", "{\"region\":\"naejangsan\"}", "{\"region\":\"내장산\"}",
			"{\"durationType\":\"TWO_NIGHTS\"}", "{\"transport\":\"GROUP_BUS\"}", "{\"maxWalkLevel\":\"EXTREME\"}"})
	@DisplayName("AC-B1 enum 허용값 밖 → 400 INVALID_REQUEST(기본 문구)이고 session_condition 행을 만들지 않는다")
	void rejectsEnumOutOfRangeWithoutRow(String body) throws Exception {
		Caller guest = newGuest();

		MvcResult result = postSession(guest.token(), body);

		ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, CREATE_CONTRACT, "/responses/400");
		assertThat(countSessionsOf(guest.userId())).isZero();
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"{\"date\":\"2026-13-01\"}", "{\"availableTimeStart\":\"09:00:00\"}",
			"{\"availableTimeStart\":\"9:00\"}", "{\"departureLat\":\"abc\"}", "{\"themeId\":\"abc\"}"})
	@DisplayName("AC-B2 형식 오류 → 400 INVALID_REQUEST, 행 미생성")
	void rejectsMalformedValuesWithoutRow(String body) throws Exception {
		Caller guest = newGuest();

		ApiJson.errorWithDefaultMessage(postSession(guest.token(), body), ErrorCode.INVALID_REQUEST);

		assertThat(countSessionsOf(guest.userId())).isZero();
	}

	@Test
	@DisplayName("AC-B4 {} → 201, sessionId 외 16개 키가 null 로 존재하고 DB 행은 user_id 만 채워진다")
	void createsEmptySession() throws Exception {
		Caller guest = newGuest();

		JsonNode data = ApiJson.successData(postSession(guest.token(), "{}"), 201);

		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.contractKeys(CREATE_CONTRACT, "/responses/201/data"));
		for (String key : ApiJson.keys(without(data, "sessionId"))) {
			assertThat(data.get(key).isNull()).as(key).isTrue();
		}
		Map<String, Object> row = sessionRow(data.get("sessionId").stringValue());
		assertThat(row.get("user_id")).isEqualTo(guest.userId());
		for (String column : FORM_COLUMNS) {
			assertThat(row.get(column)).as(column).isNull();
		}
	}

	@Test
	@DisplayName("AC-B5 범위 밖 좌표·역순 시각·과거 날짜는 검증하지 않고 그대로 저장·반환한다 (AT-06 회귀)")
	void storesUnvalidatedValuesAsIs() throws Exception {
		Caller guest = newGuest();
		String body = "{\"departureLat\":999.0,\"departureLng\":-999.0,\"availableTimeStart\":\"18:00\","
				+ "\"availableTimeEnd\":\"08:00\",\"date\":\"2000-01-01\"}";

		JsonNode data = ApiJson.successData(postSession(guest.token(), body), 201);

		assertThat(data.get("departureLat").doubleValue()).isEqualTo(999.0);
		assertThat(data.get("departureLng").doubleValue()).isEqualTo(-999.0);
		assertThat(data.get("availableTimeStart").stringValue()).isEqualTo("18:00");
		assertThat(data.get("availableTimeEnd").stringValue()).isEqualTo("08:00");
		assertThat(data.get("date").stringValue()).isEqualTo("2000-01-01");
		Map<String, Object> row = sessionRow(data.get("sessionId").stringValue());
		assertThat(row.get("departure_lat")).isEqualTo(999.0);
		assertThat(timeOf(row.get("available_time_end"))).isEqualTo(LocalTime.of(8, 0));
	}

	@Test
	@DisplayName("AC-B5 departureLat 만 있고 departureLng 가 없어도 201, lat 값만 저장·반환")
	void storesLatitudeOnly() throws Exception {
		Caller guest = newGuest();

		JsonNode data = ApiJson.successData(postSession(guest.token(), "{\"departureLat\":35.5}"), 201);

		assertThat(data.get("departureLat").doubleValue()).isEqualTo(35.5);
		assertThat(data.get("departureLng").isNull()).isTrue();
		Map<String, Object> row = sessionRow(data.get("sessionId").stringValue());
		assertThat(row.get("departure_lat")).isEqualTo(35.5);
		assertThat(row.get("departure_lng")).isNull();
	}

	@Test
	@DisplayName("AC-B6·E6 body 의 userId·budget·accommodationNeeded·groupMeta 는 무시하고 소유자는 토큰 사용자다")
	void ignoresUnknownFieldsAndBodyUserId() throws Exception {
		Caller guest = newGuest();
		Caller other = newGuest();
		String body = "{\"userId\":\"" + other.userId() + "\",\"budget\":50000,\"accommodationNeeded\":true,"
				+ "\"groupMeta\":{}}";

		MvcResult result = postSession(guest.token(), body);

		JsonNode data = ApiJson.successData(result, 201);
		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.contractKeys(CREATE_CONTRACT, "/responses/201/data"));
		assertThat(sessionRow(data.get("sessionId").stringValue()).get("user_id")).isEqualTo(guest.userId());
		assertThat(countSessionsOf(other.userId())).isZero();
		ContractAssertions.assertNoLeak(result, other.userId(), guest.token());
	}

	// ---- C. 존재 확인

	@Test
	@DisplayName("AC-C1·H3 DB 에 없는 themeId → 404 THEME_NOT_FOUND(계약 메시지), 행 미생성")
	void rejectsUnknownTheme() throws Exception {
		Caller guest = newGuest();

		MvcResult result = postSession(guest.token(), contractCreateBody(Long.MAX_VALUE));

		ContractAssertions.assertContractError(result, ErrorCode.THEME_NOT_FOUND, CREATE_CONTRACT,
				"/responses/404/themeNotFound");
		assertThat(countSessionsOf(guest.userId())).isZero();
	}

	@Test
	@DisplayName("AC-C2·H3 서명은 유효하지만 app_user 에 없는 sub → 404 USER_NOT_FOUND, 행 미생성")
	void rejectsUnknownUser() throws Exception {
		String ghost = UUID.randomUUID().toString();

		MvcResult result = postSession(JwtTestSupport.validToken(ghost, true), "{}");

		ContractAssertions.assertContractError(result, ErrorCode.USER_NOT_FOUND, CREATE_CONTRACT,
				"/responses/404/userNotFound");
		assertThat(countSessionsOf(ghost)).isZero();
	}

	@Test
	@DisplayName("AC-C3 없는 사용자 + 없는 테마 → USER_NOT_FOUND(사용자 확인이 먼저)")
	void userCheckComesBeforeTheme() throws Exception {
		MvcResult result = postSession(JwtTestSupport.validToken(UUID.randomUUID().toString(), true),
				contractCreateBody(Long.MAX_VALUE));

		ApiJson.errorWithDefaultMessage(result, ErrorCode.USER_NOT_FOUND);
	}

	@Test
	@DisplayName("AC-C3 없는 사용자 + enum 오류 → 400 (형식 검증이 먼저)")
	void validationComesBeforeUserCheck() throws Exception {
		MvcResult result = postSession(JwtTestSupport.validToken(UUID.randomUUID().toString(), true),
				"{\"region\":\"JIRISAN\"}");

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INVALID_REQUEST);
	}

	// ---- D. SES-03

	@Test
	@DisplayName("AC-D1·H2 SES-01 로 만든 세션을 같은 토큰으로 조회 → 200, data 가 SES-01 응답과 모든 값이 같다")
	void roundTripsCreatedSession() throws Exception {
		Caller guest = newGuest();
		JsonNode created = ApiJson.successData(postSession(guest.token(), contractCreateBody(newTheme())), 201);

		MvcResult result = getSession(guest.token(), created.get("sessionId").stringValue());

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(data).isEqualTo(created);
		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.contractKeys(GET_CONTRACT, "/responses/200/data"));
	}

	@Test
	@DisplayName("AC-D2 {} 로 만든 세션 조회 → 200, sessionId 외 모든 값 null")
	void readsEmptySession() throws Exception {
		Caller guest = newGuest();
		String sessionId = ApiJson.successData(postSession(guest.token(), "{}"), 201).get("sessionId")
				.stringValue();

		JsonNode data = ApiJson.successData(getSession(guest.token(), sessionId), 200);

		assertThat(data.get("sessionId").stringValue()).isEqualTo(sessionId);
		for (String key : ApiJson.keys(without(data, "sessionId"))) {
			assertThat(data.get(key).isNull()).as(key).isTrue();
		}
	}

	@Test
	@DisplayName("AC-D1 직접 넣은 본인 세션 행을 조회하면 200 이고 region 이 영문 상수다")
	void readsInsertedOwnSession() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSession(guest.userId(), "덕유산");

		JsonNode data = ApiJson.successData(getSession(guest.token(), sessionId), 200);

		assertThat(data.get("sessionId").stringValue()).isEqualTo(sessionId);
		assertThat(data.get("region").stringValue()).isEqualTo("DEOGYUSAN");
		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.contractKeys(GET_CONTRACT, "/responses/200/data"));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"random-uuid", "not-a-uuid"})
	@DisplayName("AC-D3·H3 없는 sessionId → 404 SESSION_NOT_FOUND (계약 메시지)")
	void missingSessionIsNotFound(String kind) throws Exception {
		Caller guest = newGuest();
		String sessionId = "random-uuid".equals(kind) ? UUID.randomUUID().toString() : kind;

		ContractAssertions.assertContractError(getSession(guest.token(), sessionId), ErrorCode.SESSION_NOT_FOUND,
				GET_CONTRACT, "/responses/404");
	}

	@Test
	@DisplayName("AC-D4·E6·H3 A 의 세션을 B 토큰으로 조회 → 403 FORBIDDEN, data=null, A 의 값 없음. A 토큰으로는 200")
	void otherUsersSessionIsForbidden() throws Exception {
		Caller owner = newGuest();
		Caller intruder = newGuest();
		String sessionId = insertSession(owner.userId(), "내장산");

		MvcResult forbidden = getSession(intruder.token(), sessionId);

		ContractAssertions.assertContractError(forbidden, ErrorCode.FORBIDDEN, GET_CONTRACT, "/responses/403");
		ContractAssertions.assertNoLeak(forbidden, owner.userId(), "NAEJANGSAN", intruder.token());
		ApiJson.successData(getSession(owner.token(), sessionId), 200);
	}

	@Test
	@DisplayName("AC-D5 user_id 가 NULL 인 세션은 아무 유효 토큰으로도 403 FORBIDDEN")
	void orphanSessionIsForbidden() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSession(null, "내장산");

		ApiJson.errorWithDefaultMessage(getSession(guest.token(), sessionId), ErrorCode.FORBIDDEN);
	}

	// ---- E. 인증

	@Test
	@DisplayName("AC-E1 토큰 없이 POST(유효 body) → 401, WWW-Authenticate: Bearer, 행 미생성")
	void createWithoutTokenIsUnauthorized() throws Exception {
		int before = countRows("session_condition");

		MvcResult result = postSession(null, contractCreateBody(null));

		ContractAssertions.assertContractError(result, ErrorCode.UNAUTHORIZED, CREATE_CONTRACT, "/responses/401");
		assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
		assertThat(countRows("session_condition")).isEqualTo(before);
	}

	@Test
	@DisplayName("AC-E1 토큰 없이 GET → 401 (계약 401)")
	void getWithoutTokenIsUnauthorized() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSession(owner.userId(), "내장산");

		ContractAssertions.assertContractError(getSession(null, sessionId), ErrorCode.UNAUTHORIZED, GET_CONTRACT,
				"/responses/401");
	}

	@Test
	@DisplayName("AC-E2 만료 토큰으로 POST·GET → 401")
	void expiredTokenIsUnauthorized() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSession(owner.userId(), "내장산");
		String expired = JwtTestSupport.expiredToken(owner.userId(), true);

		ApiJson.errorWithDefaultMessage(postSession(expired, "{}"), ErrorCode.UNAUTHORIZED);
		ApiJson.errorWithDefaultMessage(getSession(expired, sessionId), ErrorCode.UNAUTHORIZED);
	}

	@Test
	@DisplayName("AC-E3 X-User-Id 헤더만 보내면 401, B 토큰 + X-User-Id:A 로 A 의 세션 조회 → 403 (헤더 무시)")
	void userIdHeaderIsIgnored() throws Exception {
		Caller owner = newGuest();
		Caller intruder = newGuest();
		String sessionId = insertSession(owner.userId(), "내장산");

		MvcResult headerOnly = mockMvc.perform(get(SESSIONS_URL + "/" + sessionId)
				.header("X-User-Id", owner.userId())).andReturn();
		MvcResult spoofed = mockMvc.perform(withToken(get(SESSIONS_URL + "/" + sessionId), intruder.token())
				.header("X-User-Id", owner.userId())).andReturn();

		ApiJson.errorWithDefaultMessage(headerOnly, ErrorCode.UNAUTHORIZED);
		ApiJson.errorWithDefaultMessage(spoofed, ErrorCode.FORBIDDEN);
	}

	@Test
	@DisplayName("AC-E4 토큰 없음 + enum 오류 body → 401")
	void unauthorizedBeforeValidation() throws Exception {
		ApiJson.errorWithDefaultMessage(postSession(null, "{\"region\":\"JIRISAN\"}"), ErrorCode.UNAUTHORIZED);
	}

	@Test
	@DisplayName("AC-E7 게스트로 만든 세션은 AUTH-01 승격 후 새 회원 토큰으로 SES-03 200")
	void sessionSurvivesUpgrade() throws Exception {
		Caller guest = newGuest();
		String sessionId = ApiJson.successData(postSession(guest.token(), "{}"), 201).get("sessionId")
				.stringValue();

		Caller member = upgrade(guest);

		assertThat(member.userId()).isEqualTo(guest.userId());
		ApiJson.successData(getSession(member.token(), sessionId), 200);
	}
}
