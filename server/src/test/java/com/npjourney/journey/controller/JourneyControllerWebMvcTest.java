package com.npjourney.journey.controller;

import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.NO_CANDIDATE_CODE;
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
import com.npjourney.pipeline.orchestration.JourneyOrchestrator;
import com.npjourney.pipeline.orchestration.OrchestrationFixtures;
import com.npjourney.pipeline.orchestration.PlanInputAssembler;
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

/**
 * JourneyController(JRN-01 실제 흐름) 슬라이스: JourneyOrchestrator·CurrentUserProvider 는 mock,
 * SecurityConfig·GlobalExceptionHandler 는 실제다. 계약은 journey.create.json.
 */
@WebMvcTest(JourneyController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@DisplayName("JourneyController 슬라이스 (실제 SecurityConfig, JourneyOrchestrator mock)")
class JourneyControllerWebMvcTest {

	private static final String CONTRACT = "journey.create.json";
	private static final String JOURNEYS_URL = "/api/v1/journeys";
	private static final String SESSION_ID = "3f6c2a1e-8b4d-4c7a-9e2f-5d1b7a9c0e34";
	private static final String TOKEN = JwtTestSupport.validToken("user-a", true);

	@Autowired
	MockMvc mockMvc;
	@MockitoBean
	JourneyOrchestrator orchestrator;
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

	private static JsonNode contractNode(String pointer) {
		return ApiJson.contract(CONTRACT).at(pointer);
	}

	// ---- AC-F10 ----

	@Test
	@DisplayName("AC-F10·A4 컨트롤러가 orchestrator.create(sessionId) 를 호출해 201 + ApiResultDto.ok 로 감싼다, data 는 계약 201 예시와 JSON 값까지 같다")
	void createReturnsWrappedResponse() throws Exception {
		JourneyResponseDto response = OrchestrationFixtures.contractLikeResponse();
		given(orchestrator.create(SESSION_ID)).willReturn(response);

		MvcResult result = postJourney(sessionBody(SESSION_ID), TOKEN);

		JsonNode data = ApiJson.successData(result, 201);
		JsonNode expected = contractNode("/responses/201/data");
		ContractAssertions.assertSameShape(data, expected, "data");
		assertThat(data).isEqualTo(expected);
		verify(orchestrator).create(SESSION_ID);
	}

	@Test
	@DisplayName("AC-A4 null 값 키가 응답에 존재한다: memo, items[*].recommendReason, items[*].sourceUrl, items[2].travelTimeToNextMin")
	void nullValuedKeysArePresent() throws Exception {
		given(orchestrator.create(SESSION_ID)).willReturn(OrchestrationFixtures.contractLikeResponse());

		JsonNode data = ApiJson.successData(postJourney(sessionBody(SESSION_ID), TOKEN), 201);

		assertThat(data.has("memo")).isTrue();
		assertThat(data.get("memo").isNull()).isTrue();
		for (JsonNode item : data.get("items")) {
			assertThat(item.has("recommendReason")).isTrue();
			assertThat(item.get("recommendReason").isNull()).isTrue();
			assertThat(item.has("sourceUrl")).isTrue();
			assertThat(item.get("sourceUrl").isNull()).isTrue();
		}
		assertThat(data.get("items").get(2).has("travelTimeToNextMin")).isTrue();
		assertThat(data.get("items").get(2).get("travelTimeToNextMin").isNull()).isTrue();
	}

	@Test
	@DisplayName("AC-A6 응답의 시각 문자열이 +09:00 으로 끝난다(저장 직후 응답 규칙)")
	void timestampsKeepKstOffset() throws Exception {
		given(orchestrator.create(SESSION_ID)).willReturn(OrchestrationFixtures.contractLikeResponse());

		JsonNode data = ApiJson.successData(postJourney(sessionBody(SESSION_ID), TOKEN), 201);

		assertThat(data.get("timing").get("departureTime").stringValue()).endsWith("+09:00");
		assertThat(data.get("timing").get("returnArrivalTime").stringValue()).endsWith("+09:00");
		for (JsonNode item : data.get("items")) {
			assertThat(item.get("arrivalTime").stringValue()).endsWith("+09:00");
			assertThat(item.get("departureTime").stringValue()).endsWith("+09:00");
		}
	}

	@Test
	@DisplayName("AC-F11 성공 응답 본문에 토큰·다른 사용자 ID·스택트레이스가 없다")
	void successBodyDoesNotLeak() throws Exception {
		given(orchestrator.create(SESSION_ID)).willReturn(OrchestrationFixtures.contractLikeResponse());

		MvcResult result = postJourney(sessionBody(SESSION_ID), TOKEN);

		ApiJson.successData(result, 201);
		ContractAssertions.assertNoLeak(result, TOKEN, "user-a");
	}

	@Test
	@DisplayName("AC-F10·F12 서비스가 SESSION_NOT_FOUND 를 던지면 404, 계약 404 와 같다")
	void mapsSessionNotFound() throws Exception {
		given(orchestrator.create("missing")).willThrow(new BusinessException(ErrorCode.SESSION_NOT_FOUND));

		MvcResult result = postJourney(sessionBody("missing"), TOKEN);

		ContractAssertions.assertContractError(result, ErrorCode.SESSION_NOT_FOUND, CONTRACT, "/responses/404");
	}

	@Test
	@DisplayName("AC-F10·F12 서비스가 FORBIDDEN 을 던지면 403, data=null, 계약 403 과 같다")
	void mapsForbidden() throws Exception {
		given(orchestrator.create(SESSION_ID)).willThrow(new BusinessException(ErrorCode.FORBIDDEN));

		MvcResult result = postJourney(sessionBody(SESSION_ID), TOKEN);

		ContractAssertions.assertContractError(result, ErrorCode.FORBIDDEN, CONTRACT, "/responses/403");
	}

	@Test
	@DisplayName("AC-F10·F12 INVALID_REQUEST(후보 없음) → 400, 계약 400.noCandidate 와 같다")
	void mapsNoCandidate() throws Exception {
		given(orchestrator.create(SESSION_ID)).willThrow(
				new BusinessException(NO_CANDIDATE_CODE, JourneyOrchestrator.NO_CANDIDATE_MESSAGE));

		MvcResult result = postJourney(sessionBody(SESSION_ID), TOKEN);

		ContractAssertions.assertContractError(result, NO_CANDIDATE_CODE, CONTRACT, "/responses/400/noCandidate");
	}

	@Test
	@DisplayName("AC-F10·F12 INVALID_REQUEST(가용 시간 역전) → 400, 계약 400.invalidWindow 와 같다")
	void mapsInvalidWindow() throws Exception {
		given(orchestrator.create(SESSION_ID)).willThrow(
				new BusinessException(ErrorCode.INVALID_REQUEST, PlanInputAssembler.INVALID_WINDOW_MESSAGE));

		MvcResult result = postJourney(sessionBody(SESSION_ID), TOKEN);

		ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, CONTRACT,
				"/responses/400/invalidWindow");
	}

	@Test
	@DisplayName("AC-F10·F12 INVALID_REQUEST(빈 타임라인) → 400, 계약 400.emptyTimeline 과 같다")
	void mapsEmptyTimeline() throws Exception {
		given(orchestrator.create(SESSION_ID)).willThrow(
				new BusinessException(ErrorCode.INVALID_REQUEST, JourneyOrchestrator.EMPTY_TIMELINE_MESSAGE));

		MvcResult result = postJourney(sessionBody(SESSION_ID), TOKEN);

		ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, CONTRACT,
				"/responses/400/emptyTimeline");
	}

	@Test
	@DisplayName("AC-F10 ROUTE_CALL_FAILED → 502, 코드와 기본 메시지")
	void mapsRouteCallFailed() throws Exception {
		given(orchestrator.create(SESSION_ID)).willThrow(new BusinessException(ErrorCode.ROUTE_CALL_FAILED));

		MvcResult result = postJourney(sessionBody(SESSION_ID), TOKEN);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.ROUTE_CALL_FAILED);
	}

	@Test
	@DisplayName("AC-F10·F11 IllegalStateException → 500 INTERNAL_ERROR, 기본 메시지, 내부 사유·좌표를 노출하지 않는다")
	void mapsIllegalStateTo500WithoutLeak() throws Exception {
		given(orchestrator.create(SESSION_ID))
				.willThrow(new IllegalStateException("행렬 구간 누락 35.847,127.13 TravelTimeMatrix"));

		MvcResult result = postJourney(sessionBody(SESSION_ID), TOKEN);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INTERNAL_ERROR);
		ContractAssertions.assertNoLeak(result, TOKEN, "35.847", "TravelTimeMatrix");
	}

	// ---- AC-F6 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"{}", "{\"sessionId\":null}", "{\"sessionId\":\"\"}", "{\"sessionId\":\"   \"}"})
	@DisplayName("AC-F6·F12 sessionId 누락·null·빈 값·공백 → 400 INVALID_REQUEST, 메시지에 sessionId, 계약 400.sessionId, Orchestrator 미호출")
	void rejectsMissingSessionId(String body) throws Exception {
		MvcResult result = postJourney(body, TOKEN);

		JsonNode error = ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertThat(error.get("code").stringValue())
				.isEqualTo(contractNode("/responses/400/sessionId/error/code").stringValue());
		assertThat(error.get("message").stringValue()).contains("sessionId");
		verifyNoInteractions(orchestrator);
	}

	@Test
	@DisplayName("AC-F6 body 가 없으면 400 INVALID_REQUEST, Orchestrator 미호출")
	void rejectsMissingBody() throws Exception {
		MvcResult result = mockMvc.perform(post(JOURNEYS_URL).contentType(MediaType.APPLICATION_JSON)
				.header(HttpHeaders.AUTHORIZATION, JwtTestSupport.bearer(TOKEN))).andReturn();

		ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		verifyNoInteractions(orchestrator);
	}

	// ---- AC-F1 / F2 / F7 ----

	@Test
	@DisplayName("AC-F1·F12 토큰 없이 POST → 401, WWW-Authenticate: Bearer, 계약 401 과 같고 Orchestrator 미호출")
	void withoutTokenIsUnauthorized() throws Exception {
		MvcResult result = postJourney(sessionBody(SESSION_ID), null);

		ContractAssertions.assertContractError(result, ErrorCode.UNAUTHORIZED, CONTRACT, "/responses/401");
		assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
		verifyNoInteractions(orchestrator);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-F2 만료·위조 토큰 → 401, Orchestrator 미호출")
	void badTokensAreUnauthorized(String description, String token) throws Exception {
		ApiJson.errorWithDefaultMessage(postJourney(sessionBody(SESSION_ID), token), ErrorCode.UNAUTHORIZED);
		verifyNoInteractions(orchestrator);
	}

	@Test
	@DisplayName("AC-F7 토큰 없음 + sessionId 누락 → 400 이 아니라 401")
	void unauthorizedTakesPrecedenceOverValidation() throws Exception {
		ApiJson.errorWithDefaultMessage(postJourney("{}", null), ErrorCode.UNAUTHORIZED);
		verifyNoInteractions(orchestrator);
	}

	@Test
	@DisplayName("AC-F8 X-User-Id 헤더는 읽지 않는다: 헤더만 있고 토큰이 없으면 401, Orchestrator 미호출")
	void userIdHeaderAloneDoesNotAuthenticate() throws Exception {
		var request = post(JOURNEYS_URL).contentType(MediaType.APPLICATION_JSON).content(sessionBody(SESSION_ID))
				.header("X-User-Id", "user-a");

		ApiJson.errorWithDefaultMessage(mockMvc.perform(request).andReturn(), ErrorCode.UNAUTHORIZED);
		verifyNoInteractions(orchestrator);
	}
}
