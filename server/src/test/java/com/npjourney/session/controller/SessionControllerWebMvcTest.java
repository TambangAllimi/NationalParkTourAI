package com.npjourney.session.controller;

import static com.npjourney.session.support.SessionFixtures.CONTRACT_SESSION_ID;
import static com.npjourney.session.support.SessionFixtures.CREATE_CONTRACT;
import static com.npjourney.session.support.SessionFixtures.GET_CONTRACT;
import static com.npjourney.session.support.SessionFixtures.contractCreateBody;
import static com.npjourney.session.support.SessionFixtures.contractNode;
import static com.npjourney.session.support.SessionFixtures.contractResponse;
import static com.npjourney.session.support.SessionFixtures.emptyRequest;
import static com.npjourney.session.support.SessionFixtures.fullRequest;
import static com.npjourney.session.support.SessionFixtures.regionOnly;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.config.SecurityConfig;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.exception.GlobalExceptionHandler;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.session.dto.SessionConditionRequestDto;
import com.npjourney.session.service.SessionConditionService;
import com.npjourney.session.service.SessionRefineService;
import com.npjourney.session.support.ContractAssertions;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.JsonNode;

/**
 * SessionController 슬라이스: 서비스·CurrentUserProvider 는 mock 이고 SecurityConfig·GlobalExceptionHandler 는 실제다.
 * 상태 코드, 래퍼·키 집합, Jackson 형식 검증 400, 401, 서비스 예외의 403·404 변환을 확인한다.
 */
@WebMvcTest(SessionController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@DisplayName("SessionController 슬라이스 (실제 SecurityConfig, 서비스 mock)")
class SessionControllerWebMvcTest {

	private static final String SESSIONS_URL = "/api/v1/sessions";
	private static final String USER_ID = "0b9f1c3e-6d52-4f0e-9c1a-2f6e8b7a41d3";
	private static final String TOKEN = JwtTestSupport.validToken(USER_ID, true);

	@Autowired
	MockMvc mockMvc;
	@MockitoBean
	SessionConditionService sessionConditionService;
	@MockitoBean
	SessionRefineService sessionRefineService;
	@MockitoBean
	CurrentUserProvider currentUserProvider;

	private static MockHttpServletRequestBuilder withToken(MockHttpServletRequestBuilder request, String tokenOrNull) {
		return tokenOrNull == null ? request
				: request.header(HttpHeaders.AUTHORIZATION, JwtTestSupport.bearer(tokenOrNull));
	}

	private MvcResult postSession(String body, String tokenOrNull) throws Exception {
		return mockMvc.perform(withToken(post(SESSIONS_URL), tokenOrNull)
				.contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
	}

	private MvcResult getSession(String sessionId, String tokenOrNull) throws Exception {
		return mockMvc.perform(withToken(get(SESSIONS_URL + "/" + sessionId), tokenOrNull)).andReturn();
	}

	// ---- SES-01 정상

	@Test
	@DisplayName("AC-A1·A6·H1·H2 계약 body 로 POST → 201, data 가 계약 /responses/201/data 와 값까지 같다(HH:mm, YYYY-MM-DD)")
	void createReturns201MatchingContract() throws Exception {
		given(sessionConditionService.saveForm(any(SessionConditionRequestDto.class))).willReturn(contractResponse());

		MvcResult result = postSession(contractCreateBody(1L), TOKEN);

		JsonNode data = ApiJson.successData(result, 201);
		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.contractKeys(CREATE_CONTRACT, "/responses/201/data"));
		assertThat(data).isEqualTo(contractNode(CREATE_CONTRACT, "/responses/201/data"));
		assertThat(data.get("availableTimeStart").stringValue()).isEqualTo("08:00");
		assertThat(data.get("date").stringValue()).isEqualTo("2026-10-17");
		assertThat(data.has("travelStyle")).isTrue();
		assertThat(data.get("restLevel").isNull()).isTrue();
	}

	@Test
	@DisplayName("AC-A1·A6 계약 body 의 14필드가 HH:mm·enum·날짜로 변환되어 서비스에 그대로 전달된다")
	void createPassesParsedRequest() throws Exception {
		given(sessionConditionService.saveForm(any(SessionConditionRequestDto.class))).willReturn(contractResponse());

		postSession(contractCreateBody(1L), TOKEN);

		verify(sessionConditionService).saveForm(fullRequest(1L));
	}

	@Test
	@DisplayName("AC-B4 빈 객체 {} 도 201 이며 서비스에 모든 필드 null 인 요청을 넘긴다")
	void createAcceptsEmptyObject() throws Exception {
		given(sessionConditionService.saveForm(any(SessionConditionRequestDto.class))).willReturn(contractResponse());

		MvcResult result = postSession("{}", TOKEN);

		ApiJson.successData(result, 201);
		verify(sessionConditionService).saveForm(emptyRequest());
	}

	@Test
	@DisplayName("AC-B6 정의되지 않은 필드(userId, budget, accommodationNeeded, groupMeta)는 무시하고 201")
	void createIgnoresUnknownFields() throws Exception {
		given(sessionConditionService.saveForm(any(SessionConditionRequestDto.class))).willReturn(contractResponse());
		String body = "{\"region\":\"NAEJANGSAN\",\"userId\":\"someone-else\",\"budget\":50000,"
				+ "\"accommodationNeeded\":true,\"groupMeta\":{}}";

		MvcResult result = postSession(body, TOKEN);

		JsonNode data = ApiJson.successData(result, 201);
		assertThat(ApiJson.keys(data)).doesNotContain("userId", "budget", "accommodationNeeded", "groupMeta");
		verify(sessionConditionService).saveForm(regionOnly(ParkName.NAEJANGSAN));
	}

	// ---- SES-01 검증 400

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {
			"{\"region\":\"JIRISAN\"}",
			"{\"region\":\"naejangsan\"}",
			"{\"region\":\"내장산\"}",
			"{\"durationType\":\"TWO_NIGHTS\"}",
			"{\"transport\":\"GROUP_BUS\"}",
			"{\"maxWalkLevel\":\"EXTREME\"}"})
	@DisplayName("AC-B1·H3 enum 허용값 밖이면 400 INVALID_REQUEST, 메시지는 계약 기본 문구(입력값 미포함), 서비스 미호출")
	void rejectsEnumOutOfRange(String body) throws Exception {
		MvcResult result = postSession(body, TOKEN);

		ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, CREATE_CONTRACT, "/responses/400");
		assertThat(ApiJson.bodyText(result)).doesNotContain("JIRISAN", "naejangsan", "TWO_NIGHTS", "GROUP_BUS",
				"EXTREME");
		verifyNoInteractions(sessionConditionService);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {
			"{\"date\":\"2026-13-01\"}",
			"{\"date\":\"2026/10/17\"}",
			"{\"availableTimeStart\":\"25:00\"}",
			"{\"availableTimeStart\":\"9:00\"}",
			"{\"availableTimeStart\":\"09:00:00\"}",
			"{\"availableTimeEnd\":\"18:00:00\"}",
			"{\"departureLat\":\"abc\"}",
			"{\"themeId\":\"abc\"}"})
	@DisplayName("AC-B2 날짜·시각(HH:mm 엄격)·숫자 형식 오류는 400 INVALID_REQUEST, 서비스 미호출")
	void rejectsMalformedValues(String body) throws Exception {
		MvcResult result = postSession(body, TOKEN);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INVALID_REQUEST);
		verifyNoInteractions(sessionConditionService);
	}

	@Test
	@DisplayName("AC-B3 body 가 없으면 400 INVALID_REQUEST")
	void rejectsMissingBody() throws Exception {
		MvcResult result = mockMvc.perform(withToken(post(SESSIONS_URL), TOKEN)
				.contentType(MediaType.APPLICATION_JSON)).andReturn();

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INVALID_REQUEST);
		verifyNoInteractions(sessionConditionService);
	}

	@Test
	@DisplayName("AC-B3 깨진 JSON 은 400 INVALID_REQUEST")
	void rejectsBrokenJson() throws Exception {
		MvcResult result = postSession("{", TOKEN);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INVALID_REQUEST);
		verifyNoInteractions(sessionConditionService);
	}

	@Test
	@DisplayName("AC-B3 Content-Type: text/plain 이면 415 UNSUPPORTED_MEDIA_TYPE")
	void rejectsNonJsonContentType() throws Exception {
		MvcResult result = mockMvc.perform(withToken(post(SESSIONS_URL), TOKEN)
				.contentType(MediaType.TEXT_PLAIN).content("{}")).andReturn();

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNSUPPORTED_MEDIA_TYPE);
		verifyNoInteractions(sessionConditionService);
	}

	// ---- SES-01 서비스 예외 → 404

	@Test
	@DisplayName("AC-C1·H3 서비스가 THEME_NOT_FOUND 를 던지면 404, code·message 가 계약 404.themeNotFound 와 같다")
	void mapsThemeNotFound() throws Exception {
		given(sessionConditionService.saveForm(any(SessionConditionRequestDto.class)))
				.willThrow(new BusinessException(ErrorCode.THEME_NOT_FOUND));

		MvcResult result = postSession(contractCreateBody(Long.MAX_VALUE), TOKEN);

		ContractAssertions.assertContractError(result, ErrorCode.THEME_NOT_FOUND, CREATE_CONTRACT,
				"/responses/404/themeNotFound");
	}

	@Test
	@DisplayName("AC-C2·H3 서비스가 USER_NOT_FOUND 를 던지면 404, code·message 가 계약 404.userNotFound 와 같다")
	void mapsUserNotFound() throws Exception {
		given(sessionConditionService.saveForm(any(SessionConditionRequestDto.class)))
				.willThrow(new BusinessException(ErrorCode.USER_NOT_FOUND));

		MvcResult result = postSession("{}", TOKEN);

		ContractAssertions.assertContractError(result, ErrorCode.USER_NOT_FOUND, CREATE_CONTRACT,
				"/responses/404/userNotFound");
	}

	// ---- SES-03

	@Test
	@DisplayName("AC-D1·H2 GET /sessions/{id} → 200, data 가 계약 session.get.json /responses/200/data 와 같다")
	void getReturns200MatchingContract() throws Exception {
		given(sessionConditionService.get(CONTRACT_SESSION_ID)).willReturn(contractResponse());

		MvcResult result = getSession(CONTRACT_SESSION_ID, TOKEN);

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.contractKeys(GET_CONTRACT, "/responses/200/data"));
		assertThat(data).isEqualTo(contractNode(GET_CONTRACT, "/responses/200/data"));
	}

	@Test
	@DisplayName("AC-D3·H3 서비스가 SESSION_NOT_FOUND 를 던지면 404, 계약 404 와 같다")
	void mapsSessionNotFound() throws Exception {
		given(sessionConditionService.get("not-a-uuid")).willThrow(new BusinessException(ErrorCode.SESSION_NOT_FOUND));

		MvcResult result = getSession("not-a-uuid", TOKEN);

		ContractAssertions.assertContractError(result, ErrorCode.SESSION_NOT_FOUND, GET_CONTRACT, "/responses/404");
	}

	@Test
	@DisplayName("AC-D4·H3 서비스가 FORBIDDEN 을 던지면 403, data=null, 계약 403 과 같다")
	void mapsForbidden() throws Exception {
		given(sessionConditionService.get(CONTRACT_SESSION_ID)).willThrow(new BusinessException(ErrorCode.FORBIDDEN));

		MvcResult result = getSession(CONTRACT_SESSION_ID, TOKEN);

		ContractAssertions.assertContractError(result, ErrorCode.FORBIDDEN, GET_CONTRACT, "/responses/403");
	}

	// ---- 401

	@Test
	@DisplayName("AC-E1·E5·H3 토큰 없이 유효한 body 로 POST → 401 JSON, WWW-Authenticate: Bearer, 서비스 미호출")
	void createWithoutTokenIsUnauthorized() throws Exception {
		MvcResult result = postSession(contractCreateBody(1L), null);

		ContractAssertions.assertContractError(result, ErrorCode.UNAUTHORIZED, CREATE_CONTRACT, "/responses/401");
		assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
		verifyNoInteractions(sessionConditionService);
	}

	@Test
	@DisplayName("AC-E1·E5·H3 토큰 없이 GET → 401, 계약 401 과 같고 서비스 미호출")
	void getWithoutTokenIsUnauthorized() throws Exception {
		MvcResult result = getSession(CONTRACT_SESSION_ID, null);

		ContractAssertions.assertContractError(result, ErrorCode.UNAUTHORIZED, GET_CONTRACT, "/responses/401");
		assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
		verifyNoInteractions(sessionConditionService);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-E2 만료·위조 토큰으로 POST·GET → 401, 서비스 미호출")
	void badTokensAreUnauthorized(String description, String token) throws Exception {
		ApiJson.errorWithDefaultMessage(postSession("{}", token), ErrorCode.UNAUTHORIZED);
		ApiJson.errorWithDefaultMessage(getSession(CONTRACT_SESSION_ID, token), ErrorCode.UNAUTHORIZED);
		verifyNoInteractions(sessionConditionService);
	}

	@Test
	@DisplayName("AC-E3 X-User-Id 헤더만 보내면 401 (헤더로 사용자를 식별하지 않는다)")
	void userIdHeaderAloneIsUnauthorized() throws Exception {
		MvcResult result = mockMvc.perform(get(SESSIONS_URL + "/" + CONTRACT_SESSION_ID)
				.header("X-User-Id", USER_ID)).andReturn();

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		verifyNoInteractions(sessionConditionService);
	}

	@Test
	@DisplayName("AC-E4 토큰 없음 + enum 오류 body → 400 이 아니라 401")
	void unauthorizedTakesPrecedenceOverValidation() throws Exception {
		MvcResult result = postSession("{\"region\":\"JIRISAN\"}", null);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		verifyNoInteractions(sessionConditionService);
	}
}
