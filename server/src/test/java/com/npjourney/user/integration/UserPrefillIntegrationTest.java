package com.npjourney.user.integration;

import static com.npjourney.session.support.ConditionFixtures.PREFILL_CONTRACT;
import static com.npjourney.session.support.ConditionFixtures.PROFILE_PUT_CONTRACT;
import static com.npjourney.session.support.ConditionFixtures.REFINE_CONTRACT;
import static com.npjourney.session.support.SessionFixtures.contractCreateBody;
import static com.npjourney.session.support.SessionFixtures.contractNode;
import static com.npjourney.session.support.SessionFixtures.without;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.session.integration.ConditionIntegrationTestSupport;
import com.npjourney.session.support.ContractAssertions;
import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpHeaders;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

@DisplayName("USR-04 재방문 프리필 (통합: 실제 Security·PostgreSQL·Flyway)")
class UserPrefillIntegrationTest extends ConditionIntegrationTestSupport {

	private static final Instant BASE_TIME = Instant.parse("2026-10-01T00:00:00Z");

	// ---- K1·K2·K3 응답 모양

	@Test
	@DisplayName("AC-K1·L2·L3 프로필과 세션이 있는 사용자: 200, 키는 profile·lastSession, profile 7키, lastSession 17키이고 계약 /responses/200/data 와 값이 같다(SES-01·SES-02·USR-03 시나리오)")
	void returnsProfileAndLastSessionMatchingContract() throws Exception {
		Caller guest = newGuest();
		Long themeId = newTheme();
		ApiJson.successData(putProfile(guest.token(), guest.userId(),
				contractNode(PROFILE_PUT_CONTRACT, "/request/body").toString()), 200);
		String sessionId = ApiJson.successData(postSession(guest.token(), contractCreateBody(themeId)), 201)
				.get("sessionId").stringValue();
		givenExtraction(new ExtractedConditionDto(null, null, null, null, null, null, null, RestLevel.OFTEN));
		ApiJson.successData(postExtract(guest.token(), extractBody(sessionId,
				contractNode(REFINE_CONTRACT, "/request/body/userText").stringValue(), "PHOTO_FOCUS")), 200);

		MvcResult result = getPrefill(guest.token(), guest.userId());

		JsonNode data = ApiJson.successData(result, 200);
		JsonNode contract = contractNode(PREFILL_CONTRACT, "/responses/200/data");
		assertThat(ApiJson.keys(data)).containsExactly("lastSession", "profile");
		assertThat(ApiJson.keys(data.get("profile"))).isEqualTo(ApiJson.keys(contract.get("profile"))).hasSize(7);
		assertThat(ApiJson.keys(data.get("lastSession"))).isEqualTo(ApiJson.keys(contract.get("lastSession")))
				.hasSize(17);
		assertThat(without(data.get("profile"), "userId", "updatedAt"))
				.isEqualTo(without(contract.get("profile"), "userId", "updatedAt"));
		assertThat(data.get("profile").get("userId").stringValue()).isEqualTo(guest.userId());
		assertThat(without(data.get("lastSession"), "sessionId", "themeId"))
				.isEqualTo(without(contract.get("lastSession"), "sessionId", "themeId"));
		assertThat(data.get("lastSession").get("sessionId").stringValue()).isEqualTo(sessionId);
		JsonNode ses03 = ApiJson.successData(getSession(guest.token(), sessionId), 200);
		assertThat(data.get("lastSession")).isEqualTo(ses03);
		ContractAssertions.assertNoLeak(result, guest.token());
	}

	@Test
	@DisplayName("AC-K2·L2 프로필도 세션도 없는 새 게스트: 200, profile 은 7필드가 모두 null 인 객체(null 아님), lastSession 은 null 키 (계약 /responses/200FirstVisit/data)")
	void firstVisit() throws Exception {
		Caller guest = newGuest();

		JsonNode data = ApiJson.successData(getPrefill(guest.token(), guest.userId()), 200);

		assertThat(data).isEqualTo(contractNode(PREFILL_CONTRACT, "/responses/200FirstVisit/data"));
		assertThat(data.get("profile").isObject()).isTrue();
		assertThat(data.has("lastSession")).isTrue();
		assertThat(data.get("lastSession").isNull()).isTrue();
	}

	@Test
	@DisplayName("AC-K3 프로필만 있으면 profile 값 + lastSession=null, 세션만 있으면 profile 전부 null + lastSession 값")
	void onlyOneSide() throws Exception {
		Caller profileOnly = newGuest();
		Caller sessionOnly = newGuest();
		insertProfile(profileOnly.userId(), "가볍게", "힐링", "한식", "자차", "역사");
		String sessionId = insertFullFormSession(sessionOnly.userId());

		JsonNode withProfile = ApiJson.successData(getPrefill(profileOnly.token(), profileOnly.userId()), 200);
		JsonNode withSession = ApiJson.successData(getPrefill(sessionOnly.token(), sessionOnly.userId()), 200);

		assertThat(withProfile.get("profile").get("staminaLevel").stringValue()).isEqualTo("LIGHT");
		assertThat(withProfile.get("lastSession").isNull()).isTrue();
		assertThat(withSession.get("profile").get("userId").isNull()).isTrue();
		assertThat(withSession.get("profile").get("staminaLevel").isNull()).isTrue();
		assertThat(withSession.get("lastSession").get("sessionId").stringValue()).isEqualTo(sessionId);
	}

	// ---- K4 최신 1건

	@Test
	@DisplayName("AC-K4 세션이 여러 개면 created_at 이 가장 최근인 것이 lastSession 이다. 다른 사용자의 더 최신 세션과 소유자 NULL 세션은 나오지 않는다")
	void picksLatestOwnSession() throws Exception {
		Caller guest = newGuest();
		Caller other = newGuest();
		String oldest = insertSessionWith(guest.userId(), Map.of("region", "내장산"));
		String latest = insertSessionWith(guest.userId(), Map.of("region", "덕유산"));
		String middle = insertSessionWith(guest.userId(), Map.of("region", "내장산"));
		String othersNewer = insertSessionWith(other.userId(), Map.of("region", "내장산"));
		String orphanNewer = insertSessionWith(null, Map.of("region", "내장산"));
		setSessionCreatedAt(oldest, BASE_TIME);
		setSessionCreatedAt(middle, BASE_TIME.plus(1, ChronoUnit.DAYS));
		setSessionCreatedAt(latest, BASE_TIME.plus(2, ChronoUnit.DAYS));
		setSessionCreatedAt(othersNewer, BASE_TIME.plus(30, ChronoUnit.DAYS));
		setSessionCreatedAt(orphanNewer, BASE_TIME.plus(31, ChronoUnit.DAYS));

		JsonNode data = ApiJson.successData(getPrefill(guest.token(), guest.userId()), 200);

		assertThat(data.get("lastSession").get("sessionId").stringValue()).isEqualTo(latest);
		assertThat(data.get("lastSession").get("region").stringValue()).isEqualTo("DEOGYUSAN");
	}

	@Test
	@DisplayName("AC-K8 SES-02 로 travelStyle·restLevel 이 채워진 세션이 최신이면 lastSession 에 그 값이 있다")
	void lastSessionReflectsRefine() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertFullFormSession(guest.userId());
		ApiJson.successData(postExtract(guest.token(), extractBody(sessionId, null, "PHOTO_FOCUS", "REST_OFTEN")), 200);

		JsonNode data = ApiJson.successData(getPrefill(guest.token(), guest.userId()), 200);

		assertThat(data.get("lastSession").get("travelStyle").stringValue()).isEqualTo("사진 위주");
		assertThat(data.get("lastSession").get("restLevel").stringValue()).isEqualTo("OFTEN");
		verifyNoInteractions(conditionExtraction);
	}

	// ---- K5 인가

	@Test
	@DisplayName("AC-K5·L4 남의 userId 는 403(계약 기본 문구, 남의 세션·프로필 값이 본문에 없음), 없는 userId 는 404 USER_NOT_FOUND, 토큰 없음은 401")
	void authorization() throws Exception {
		Caller owner = newGuest();
		Caller intruder = newGuest();
		insertProfile(owner.userId(), "적극적", "비밀여행스타일", "비밀음식", "대중교통", "비밀관심사");
		insertSessionWith(owner.userId(), Map.of("companion", "비밀동반자"));

		MvcResult forbidden = getPrefill(intruder.token(), owner.userId());
		MvcResult notFound = getPrefill(intruder.token(), UUID.randomUUID().toString());
		MvcResult unauthorized = getPrefill(null, owner.userId());

		ContractAssertions.assertContractError(forbidden, ErrorCode.FORBIDDEN, PREFILL_CONTRACT, "/responses/403");
		ContractAssertions.assertNoLeak(forbidden, "비밀여행스타일", "비밀음식", "비밀관심사", "비밀동반자", owner.userId());
		ContractAssertions.assertContractError(notFound, ErrorCode.USER_NOT_FOUND, PREFILL_CONTRACT, "/responses/404");
		ContractAssertions.assertContractError(unauthorized, ErrorCode.UNAUTHORIZED, PREFILL_CONTRACT,
				"/responses/401");
		assertThat(unauthorized.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-K5 만료·위조 토큰은 401")
	void badTokensAreUnauthorized(String description, String token) throws Exception {
		Caller guest = newGuest();

		ApiJson.errorWithDefaultMessage(getPrefill(token, guest.userId()), ErrorCode.UNAUTHORIZED);
	}

	// ---- K6 읽기 전용

	@Test
	@DisplayName("AC-K6 호출 전후로 user_profile·session_condition·event_log 의 행 수와 값이 같다(프로필이 없어도 행을 만들지 않는다)")
	void prefillIsReadOnly() throws Exception {
		Caller withData = newGuest();
		Caller fresh = newGuest();
		insertProfile(withData.userId(), "보통", "힐링", "한식", "자차", "역사");
		String sessionId = insertFullFormSession(withData.userId());
		int profiles = countRows("user_profile");
		int sessions = countRows("session_condition");
		int events = countRows("event_log");
		Map<String, Object> profileBefore = profileRow(withData.userId());
		Map<String, Object> sessionBefore = sessionRow(sessionId);

		ApiJson.successData(getPrefill(withData.token(), withData.userId()), 200);
		ApiJson.successData(getPrefill(fresh.token(), fresh.userId()), 200);

		assertThat(countRows("user_profile")).isEqualTo(profiles);
		assertThat(countRows("session_condition")).isEqualTo(sessions);
		assertThat(countRows("event_log")).isEqualTo(events);
		assertThat(profileRow(withData.userId())).isEqualTo(profileBefore);
		assertThat(sessionRow(sessionId)).isEqualTo(sessionBefore);
		assertThat(countProfiles(fresh.userId())).isZero();
	}

	// ---- K7 LocalTime

	@Test
	@DisplayName("AC-K7 lastSession.availableTimeStart/End 는 \"08:00\"/\"18:00\" 이고 DB(to_char)와 같으며 같은 세션의 SES-03 응답 값과도 같다")
	void lastSessionKeepsLocalTime() throws Exception {
		Caller guest = newGuest();
		Long themeId = newTheme();
		String sessionId = ApiJson.successData(postSession(guest.token(), contractCreateBody(themeId)), 201)
				.get("sessionId").stringValue();

		JsonNode lastSession = ApiJson.successData(getPrefill(guest.token(), guest.userId()), 200).get("lastSession");
		JsonNode ses03 = ApiJson.successData(getSession(guest.token(), sessionId), 200);

		assertThat(lastSession.get("availableTimeStart").stringValue()).isEqualTo("08:00");
		assertThat(lastSession.get("availableTimeEnd").stringValue()).isEqualTo("18:00");
		assertThat(timeColumn(sessionId, "available_time_start")).isEqualTo("08:00");
		assertThat(timeColumn(sessionId, "available_time_end")).isEqualTo("18:00");
		assertThat(lastSession.get("availableTimeStart")).isEqualTo(ses03.get("availableTimeStart"));
		assertThat(lastSession.get("availableTimeEnd")).isEqualTo(ses03.get("availableTimeEnd"));
		assertThat(List.of(lastSession.get("departureLat").doubleValue(), lastSession.get("departureLng").doubleValue()))
				.containsExactly(35.847, 127.13);
	}
}
