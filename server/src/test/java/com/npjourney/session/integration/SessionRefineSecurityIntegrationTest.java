package com.npjourney.session.integration;

import static com.npjourney.session.support.ConditionFixtures.REFINE_CONTRACT;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.session.support.ContractAssertions;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

@DisplayName("SES-02 인증·인가·입력 오류 (통합: 실제 SecurityConfig·PostgreSQL)")
class SessionRefineSecurityIntegrationTest extends ConditionIntegrationTestSupport {

	private static final String USER_TEXT = "자유 텍스트";
	private static final String ERROR_400_INVALID = "/responses/400/invalidValue";

	// ---- G1 토큰

	@Test
	@DisplayName("AC-G1·L4 토큰이 없으면 401 UNAUTHORIZED(계약 기본 문구, WWW-Authenticate: Bearer)이고 DB 불변, 호출 0회")
	void withoutTokenIsUnauthorized() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertFullFormSession(guest.userId());
		Map<String, Object> rowBefore = sessionRow(sessionId);
		int eventsBefore = countAllEvents();

		MvcResult result = postExtract(null, extractBody(sessionId, USER_TEXT, "PHOTO_FOCUS"));

		ContractAssertions.assertContractError(result, ErrorCode.UNAUTHORIZED, REFINE_CONTRACT, "/responses/401");
		assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
		assertThat(sessionRow(sessionId)).isEqualTo(rowBefore);
		assertThat(countAllEvents()).isEqualTo(eventsBefore);
		verifyNoInteractions(conditionExtraction);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-G1 만료·위조 토큰도 401 이고 DB 불변, 호출 0회")
	void badTokensAreUnauthorized(String description, String token) throws Exception {
		Caller guest = newGuest();
		String sessionId = insertFullFormSession(guest.userId());
		Map<String, Object> rowBefore = sessionRow(sessionId);

		MvcResult result = postExtract(token, extractBody(sessionId, USER_TEXT, "PHOTO_FOCUS"));

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		assertThat(sessionRow(sessionId)).isEqualTo(rowBefore);
		verifyNoInteractions(conditionExtraction);
	}

	@Test
	@DisplayName("AC-G1 X-User-Id 헤더만으로는 401 (사칭 방지)")
	void userIdHeaderAloneIsUnauthorized() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertFullFormSession(guest.userId());

		MvcResult result = mockMvc.perform(post(EXTRACT_URL).contentType(MediaType.APPLICATION_JSON)
				.content(extractBody(sessionId, null, "PHOTO_FOCUS")).header("X-User-Id", guest.userId()))
				.andReturn();

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		assertThat(sessionRow(sessionId).get("travel_style")).isNull();
	}

	@Test
	@DisplayName("AC-G7 토큰 없음 + 잘못된 body 는 400 이 아니라 401 이다")
	void unauthorizedBeforeValidation() throws Exception {
		MvcResult result = postExtract(null, "{}");

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
	}

	// ---- G2·G3·G9 소유권·존재

	@Test
	@DisplayName("AC-G2·G11·L4 남의 세션이면 403 FORBIDDEN(계약 기본 문구, data=null), A 의 값이 본문에 없고 세션·event_log 불변, 호출 0회. 소유자 토큰으로는 200")
	void otherUsersSessionIsForbidden() throws Exception {
		Caller owner = newGuest();
		Caller intruder = newGuest();
		String sessionId = insertSessionWith(owner.userId(), Map.of("companion", "비밀동반자", "food_pref", "한식"));
		Map<String, Object> rowBefore = sessionRow(sessionId);
		int eventsBefore = countAllEvents();

		MvcResult forbidden = postExtract(intruder.token(), extractBody(sessionId, USER_TEXT, "PHOTO_FOCUS"));

		ContractAssertions.assertContractError(forbidden, ErrorCode.FORBIDDEN, REFINE_CONTRACT, "/responses/403");
		ContractAssertions.assertNoLeak(forbidden, "비밀동반자", owner.userId(), owner.token(), intruder.token());
		assertThat(sessionRow(sessionId)).isEqualTo(rowBefore);
		assertThat(sessionRow(sessionId).get("travel_style")).isNull();
		assertThat(sessionRow(sessionId).get("refine_text")).isNull();
		assertThat(countAllEvents()).isEqualTo(eventsBefore);
		verifyNoInteractions(conditionExtraction);

		givenExtraction(ExtractedConditionDto.empty());
		JsonNode ownerData = ApiJson.successData(
				postExtract(owner.token(), extractBody(sessionId, USER_TEXT, "PHOTO_FOCUS")), 200);
		assertThat(ownerData.get("travelStyle").stringValue()).isEqualTo("사진 위주");
	}

	@Test
	@DisplayName("AC-G3·L4 존재하지 않는 sessionId 는 404 SESSION_NOT_FOUND(계약 기본 문구), 호출 0회, event_log 증가 없음")
	void missingSessionIsNotFound() throws Exception {
		Caller guest = newGuest();
		int eventsBefore = countAllEvents();

		MvcResult result = postExtract(guest.token(), extractBody(UUID.randomUUID().toString(), USER_TEXT, "PHOTO_FOCUS"));

		ContractAssertions.assertContractError(result, ErrorCode.SESSION_NOT_FOUND, REFINE_CONTRACT,
				"/responses/404");
		assertThat(countAllEvents()).isEqualTo(eventsBefore);
		verifyNoInteractions(conditionExtraction);
	}

	@Test
	@DisplayName("AC-G9 소유자가 NULL 인 세션은 403")
	void orphanSessionIsForbidden() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertSessionWith(null, Map.of("region", "내장산"));

		MvcResult result = postExtract(guest.token(), extractBody(sessionId, USER_TEXT, "PHOTO_FOCUS"));

		ApiJson.errorWithDefaultMessage(result, ErrorCode.FORBIDDEN);
		assertThat(sessionRow(sessionId).get("travel_style")).isNull();
		verifyNoInteractions(conditionExtraction);
	}

	// ---- G4 sessionId 누락

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"{}", "{\"sessionId\":null}", "{\"sessionId\":\"\"}", "{\"sessionId\":\"   \"}",
			"{\"userText\":\"텍스트\",\"quickAnswers\":[\"PHOTO_FOCUS\"]}"})
	@DisplayName("AC-G4·L4 sessionId 누락·null·빈·공백은 400 INVALID_REQUEST 이고 메시지에 sessionId 포함, 호출 0회")
	void missingSessionIdIsBadRequest(String body) throws Exception {
		Caller guest = newGuest();

		MvcResult result = postExtract(guest.token(), body);

		JsonNode error = ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertThat(error.get("message").stringValue()).contains("sessionId");
		assertThat(error.get("code").stringValue()).isEqualTo(ApiJson.contract(REFINE_CONTRACT)
				.at("/responses/400/sessionIdMissing/error/code").stringValue());
		verifyNoInteractions(conditionExtraction);
	}

	// ---- G5·G6 칩 코드

	@ParameterizedTest(name = "[{index}] quickAnswers={0}")
	@ValueSource(strings = {"[\"UNKNOWN\"]", "[\"PHOTO_FOCUS\",\"UNKNOWN\"]", "[\"UNKNOWN\",\"PHOTO_FOCUS\"]",
			"[null]", "[\"PHOTO_FOCUS\",null]", "[\"\"]", "[\"   \"]", "[\"photo_focus\"]", "[\"PHOTO_FOCUS \"]",
			"[\" PHOTO_FOCUS\"]", "[\"Photo_Focus\"]"})
	@DisplayName("AC-G5·G6·L4 모르는 코드·null·빈·공백·대소문자 다른 원소는 400(계약 기본 문구, 입력값 미포함), 알려진 칩이 섞여도 아무것도 저장하지 않고 userText 가 있어도 호출 0회")
	void unknownChipsAreRejectedWithoutSaving(String quickAnswersJson) throws Exception {
		Caller guest = newGuest();
		String sessionId = insertFullFormSession(guest.userId());
		Map<String, Object> rowBefore = sessionRow(sessionId);
		int eventsBefore = countAllEvents();
		String body = "{\"sessionId\":\"" + sessionId + "\",\"userText\":\"" + USER_TEXT + "\",\"quickAnswers\":"
				+ quickAnswersJson + "}";

		MvcResult result = postExtract(guest.token(), body);

		ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, REFINE_CONTRACT,
				ERROR_400_INVALID);
		assertThat(ApiJson.bodyText(result)).doesNotContain("UNKNOWN").doesNotContain("photo_focus");
		assertThat(sessionRow(sessionId)).isEqualTo(rowBefore);
		assertThat(countAllEvents()).isEqualTo(eventsBefore);
		verifyNoInteractions(conditionExtraction);
	}

	// ---- G7 순서

	@Test
	@DisplayName("AC-G7 모르는 칩 + 없는 sessionId 는 404 가 아니라 400 이다(코드 파싱이 세션 조회보다 먼저)")
	void chipParsingComesBeforeSessionLookup() throws Exception {
		Caller guest = newGuest();

		MvcResult result = postExtract(guest.token(), extractBody(UUID.randomUUID().toString(), null, "UNKNOWN"));

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INVALID_REQUEST);
	}

	@Test
	@DisplayName("AC-G7 없는 sessionId + 다른 사용자 토큰은 404, 존재하는 남의 세션 + 같은 토큰은 403 (404 → 403 순서)")
	void notFoundComesBeforeForbidden() throws Exception {
		Caller owner = newGuest();
		Caller other = newGuest();
		String sessionId = insertSessionWith(owner.userId(), Map.of("region", "내장산"));

		MvcResult missing = postExtract(other.token(), extractBody(UUID.randomUUID().toString(), null, "PHOTO_FOCUS"));
		MvcResult existing = postExtract(other.token(), extractBody(sessionId, null, "PHOTO_FOCUS"));

		ApiJson.errorWithDefaultMessage(missing, ErrorCode.SESSION_NOT_FOUND);
		ApiJson.errorWithDefaultMessage(existing, ErrorCode.FORBIDDEN);
	}

	// ---- G8 body 형식

	@Test
	@DisplayName("AC-G8 body 가 없으면 400")
	void missingBodyIsBadRequest() throws Exception {
		Caller guest = newGuest();

		MvcResult result = mockMvc.perform(withToken(post(EXTRACT_URL), guest.token())
				.contentType(MediaType.APPLICATION_JSON)).andReturn();

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INVALID_REQUEST);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"{", "not json", "{\"quickAnswers\":{\"a\":1}}", "{\"userText\":{\"a\":1}}",
			"{\"sessionId\":\"x\",\"quickAnswers\":{\"a\":1}}", "{\"sessionId\":\"x\",\"userText\":{\"a\":1}}"})
	@DisplayName("AC-G8 깨진 JSON·배열이 아닌 quickAnswers·객체인 userText 는 400")
	void malformedBodiesAreBadRequest(String body) throws Exception {
		Caller guest = newGuest();

		MvcResult result = postExtract(guest.token(), body);

		ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		verifyNoInteractions(conditionExtraction);
	}

	@Test
	@DisplayName("AC-G8 Content-Type 이 text/plain 이면 415 UNSUPPORTED_MEDIA_TYPE")
	void nonJsonContentTypeIsUnsupportedMediaType() throws Exception {
		Caller guest = newGuest();
		String sessionId = insertFullFormSession(guest.userId());

		MvcResult result = mockMvc.perform(withToken(post(EXTRACT_URL), guest.token())
				.contentType(MediaType.TEXT_PLAIN).content(extractBody(sessionId, null, "PHOTO_FOCUS"))).andReturn();

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNSUPPORTED_MEDIA_TYPE);
		assertThat(sessionRow(sessionId).get("travel_style")).isNull();
	}

	// ---- G11 노출 금지

	@Test
	@DisplayName("AC-G11 성공 응답 본문에 토큰·다른 사용자의 userId·스택트레이스가 없다")
	void successResponseDoesNotLeak() throws Exception {
		Caller guest = newGuest();
		Caller other = newGuest();
		String sessionId = insertFullFormSession(guest.userId());

		MvcResult result = postExtract(guest.token(), extractBody(sessionId, null, "PHOTO_FOCUS"));

		ApiJson.successData(result, 200);
		ContractAssertions.assertNoLeak(result, guest.token(), other.userId(), other.token(), guest.userId());
	}
}
