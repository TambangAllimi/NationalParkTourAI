package com.npjourney.journey.controller;

import static com.npjourney.session.support.SessionFixtures.JOURNEY_CONTRACT;
import static com.npjourney.session.support.SessionFixtures.contractNode;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.config.SecurityConfig;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.exception.GlobalExceptionHandler;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.service.StubJourneyFactory;
import com.npjourney.journey.service.StubJourneyService;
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
import tools.jackson.databind.JsonNode;

/** JourneyController(JRN-01 스텁) 슬라이스: 서비스·CurrentUserProvider 는 mock, SecurityConfig·핸들러는 실제다. */
@WebMvcTest(JourneyController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@DisplayName("JourneyController 슬라이스 (실제 SecurityConfig, 서비스 mock)")
class JourneyControllerWebMvcTest {

	private static final String JOURNEYS_URL = "/api/v1/journeys";
	private static final String SESSION_ID = "3f6c2a1e-8b4d-4c7a-9e2f-5d1b7a9c0e34";
	private static final String TOKEN = JwtTestSupport.validToken("user-a", true);

	@Autowired
	MockMvc mockMvc;
	@MockitoBean
	StubJourneyService stubJourneyService;
	@MockitoBean
	CurrentUserProvider currentUserProvider;

	private MvcResult postJourney(String body, String tokenOrNull) throws Exception {
		var request = post(JOURNEYS_URL).contentType(MediaType.APPLICATION_JSON).content(body);
		if (tokenOrNull != null) {
			request.header(HttpHeaders.AUTHORIZATION, JwtTestSupport.bearer(tokenOrNull));
		}
		return mockMvc.perform(request).andReturn();
	}

	private static String sessionBody(String sessionId) {
		return "{\"sessionId\":\"" + sessionId + "\"}";
	}

	@Test
	@DisplayName("AC-F1·F2·H2 201 이고 data 가 계약 journey.stub.json /responses/201/data 와 JSON 값까지 같다(+09:00 포함)")
	void createReturnsContractStub() throws Exception {
		// 스텁 값을 먼저 만든다(given(...) 안에서 예외가 나면 미완료 stubbing 이 다음 테스트로 번진다).
		JourneyResponseDto stub = StubJourneyFactory.naejangsanDayTrip();
		given(stubJourneyService.create(SESSION_ID)).willReturn(stub);

		MvcResult result = postJourney(sessionBody(SESSION_ID), TOKEN);

		JsonNode data = ApiJson.successData(result, 201);
		JsonNode expected = contractNode(JOURNEY_CONTRACT, "/responses/201/data");
		ContractAssertions.assertSameShape(data, expected, "data");
		assertThat(data).isEqualTo(expected);
		verify(stubJourneyService).create(SESSION_ID);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"{}", "{\"sessionId\":null}", "{\"sessionId\":\"\"}", "{\"sessionId\":\"   \"}"})
	@DisplayName("AC-F7·H3 sessionId 누락·null·빈 값·공백 → 400 INVALID_REQUEST, 메시지에 sessionId, 서비스 미호출")
	void rejectsMissingSessionId(String body) throws Exception {
		MvcResult result = postJourney(body, TOKEN);

		JsonNode error = ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertThat(error.get("code").stringValue())
				.isEqualTo(contractNode(JOURNEY_CONTRACT, "/responses/400/error/code").stringValue());
		assertThat(error.get("message").stringValue()).contains("sessionId");
		verifyNoInteractions(stubJourneyService);
	}

	@Test
	@DisplayName("AC-F7 body 가 없으면 400 INVALID_REQUEST, 서비스 미호출")
	void rejectsMissingBody() throws Exception {
		MvcResult result = mockMvc.perform(post(JOURNEYS_URL).contentType(MediaType.APPLICATION_JSON)
				.header(HttpHeaders.AUTHORIZATION, JwtTestSupport.bearer(TOKEN))).andReturn();

		ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		verifyNoInteractions(stubJourneyService);
	}

	@Test
	@DisplayName("AC-F8·H3 서비스가 SESSION_NOT_FOUND 를 던지면 404, 계약 404 와 같다")
	void mapsSessionNotFound() throws Exception {
		given(stubJourneyService.create("missing")).willThrow(new BusinessException(ErrorCode.SESSION_NOT_FOUND));

		MvcResult result = postJourney(sessionBody("missing"), TOKEN);

		ContractAssertions.assertContractError(result, ErrorCode.SESSION_NOT_FOUND, JOURNEY_CONTRACT,
				"/responses/404");
	}

	@Test
	@DisplayName("AC-F9·H3 서비스가 FORBIDDEN 을 던지면 403, data=null, 계약 403 과 같다")
	void mapsForbidden() throws Exception {
		given(stubJourneyService.create(SESSION_ID)).willThrow(new BusinessException(ErrorCode.FORBIDDEN));

		MvcResult result = postJourney(sessionBody(SESSION_ID), TOKEN);

		ContractAssertions.assertContractError(result, ErrorCode.FORBIDDEN, JOURNEY_CONTRACT, "/responses/403");
	}

	@Test
	@DisplayName("AC-E1·E5·H3 토큰 없이 POST → 401, WWW-Authenticate: Bearer, 계약 401 과 같고 서비스 미호출")
	void withoutTokenIsUnauthorized() throws Exception {
		MvcResult result = postJourney(sessionBody(SESSION_ID), null);

		ContractAssertions.assertContractError(result, ErrorCode.UNAUTHORIZED, JOURNEY_CONTRACT, "/responses/401");
		assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
		verifyNoInteractions(stubJourneyService);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-E2 만료·위조 토큰 → 401, 서비스 미호출")
	void badTokensAreUnauthorized(String description, String token) throws Exception {
		ApiJson.errorWithDefaultMessage(postJourney(sessionBody(SESSION_ID), token), ErrorCode.UNAUTHORIZED);
		verifyNoInteractions(stubJourneyService);
	}

	@Test
	@DisplayName("AC-E4 토큰 없음 + sessionId 누락 → 400 이 아니라 401")
	void unauthorizedTakesPrecedenceOverValidation() throws Exception {
		ApiJson.errorWithDefaultMessage(postJourney("{}", null), ErrorCode.UNAUTHORIZED);
		verifyNoInteractions(stubJourneyService);
	}
}
