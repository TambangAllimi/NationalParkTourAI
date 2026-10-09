package com.npjourney.session.controller;

import static com.npjourney.session.support.ConditionFixtures.REFINE_CONTRACT;
import static com.npjourney.session.support.ConditionFixtures.responseOf;
import static com.npjourney.session.support.SessionFixtures.contractNode;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.config.SecurityConfig;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.exception.GlobalExceptionHandler;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.session.dto.ConditionExtractRequestDto;
import com.npjourney.session.dto.ConditionExtractResponseDto;
import com.npjourney.session.service.SessionConditionService;
import com.npjourney.session.service.SessionRefineService;
import com.npjourney.session.support.ContractAssertions;
import java.util.Arrays;
import java.util.List;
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
 * SES-02 컨트롤러 슬라이스: 서비스·CurrentUserProvider 는 mock 이고 SecurityConfig·GlobalExceptionHandler 는 실제다.
 * 상태 코드, 래퍼·평면 18키, 요청 변환, 400, 401, 서비스 예외의 403·404 변환을 확인한다.
 */
@WebMvcTest(SessionController.class)
@Import({SecurityConfig.class, GlobalExceptionHandler.class})
@DisplayName("SES-02 SessionController 슬라이스 (실제 SecurityConfig, 서비스 mock)")
class SessionExtractWebMvcTest {

	private static final String EXTRACT_URL = "/api/v1/sessions/extract";
	private static final String USER_ID = "0b9f1c3e-6d52-4f0e-9c1a-2f6e8b7a41d3";
	private static final String SESSION_ID = "3f6c2a1e-8b4d-4c7a-9e2f-5d1b7a9c0e34";
	private static final String TOKEN = JwtTestSupport.validToken(USER_ID, true);

	@Autowired
	MockMvc mockMvc;
	@MockitoBean
	SessionConditionService sessionConditionService;
	@MockitoBean
	SessionRefineService sessionRefineService;
	@MockitoBean
	CurrentUserProvider currentUserProvider;

	private MvcResult postExtract(String body, String tokenOrNull) throws Exception {
		MockHttpServletRequestBuilder request = post(EXTRACT_URL).contentType(MediaType.APPLICATION_JSON)
				.content(body);
		if (tokenOrNull != null) {
			request.header(HttpHeaders.AUTHORIZATION, JwtTestSupport.bearer(tokenOrNull));
		}
		return mockMvc.perform(request).andReturn();
	}

	private void givenServiceReturns(ConditionExtractResponseDto response) {
		given(sessionRefineService.extractAndSave(any(ConditionExtractRequestDto.class))).willReturn(response);
	}

	// ---- 정상

	@Test
	@DisplayName("AC-L1·L2·L3·L6 칩 + 텍스트 → 200, data 는 평면 18키이고 계약 /responses/200/data 와 값까지 같다")
	void returns200MatchingContract() throws Exception {
		givenServiceReturns(new ConditionExtractResponseDto(responseOf("사진 위주", RestLevel.OFTEN), false));
		String body = "{\"sessionId\":\"" + SESSION_ID + "\",\"userText\":\"사진 찍기 좋은 곳으로\",\"quickAnswers\":[\"PHOTO_FOCUS\"]}";

		MvcResult result = postExtract(body, TOKEN);

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(ApiJson.keys(data)).hasSize(18).isEqualTo(ApiJson.contractKeys(REFINE_CONTRACT,
				"/responses/200/data"));
		assertThat(data).isEqualTo(contractNode(REFINE_CONTRACT, "/responses/200/data"));
		assertThat(data.has("condition")).isFalse();
		assertThat(data.get("availableTimeStart").stringValue()).isEqualTo("08:00");
		assertThat(data.get("extractionFailed").isBoolean()).isTrue();
		assertThat(data.get("extractionFailed").booleanValue()).isFalse();
	}

	@Test
	@DisplayName("AC-E1·L2 extractionFailed=true 응답도 200 이고 계약 /responses/200ExtractionFailed/data 와 같다")
	void returns200ExtractionFailedMatchingContract() throws Exception {
		givenServiceReturns(new ConditionExtractResponseDto(responseOf("사진 위주", null), true));

		MvcResult result = postExtract("{\"sessionId\":\"" + SESSION_ID + "\",\"userText\":\"텍스트\"}", TOKEN);

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(data).isEqualTo(contractNode(REFINE_CONTRACT, "/responses/200ExtractionFailed/data"));
		assertThat(data.get("restLevel").isNull()).isTrue();
		assertThat(data.get("extractionFailed").booleanValue()).isTrue();
	}

	@Test
	@DisplayName("SES-02 는 리소스를 만들지 않으므로 201 이 아니라 200 이다")
	void statusIs200NotCreated() throws Exception {
		givenServiceReturns(new ConditionExtractResponseDto(responseOf(null, null), false));

		MvcResult result = postExtract("{\"sessionId\":\"" + SESSION_ID + "\"}", TOKEN);

		assertThat(result.getResponse().getStatus()).isEqualTo(200);
	}

	@Test
	@DisplayName("요청 변환: sessionId·userText·quickAnswers 가 그대로 서비스에 전달된다")
	void passesParsedRequest() throws Exception {
		givenServiceReturns(new ConditionExtractResponseDto(responseOf(null, null), false));
		String body = "{\"sessionId\":\"" + SESSION_ID + "\",\"userText\":\"  원문 \",\"quickAnswers\":[\"PHOTO_FOCUS\",\"REST_OFTEN\",\"PHOTO_FOCUS\"]}";

		postExtract(body, TOKEN);

		verify(sessionRefineService).extractAndSave(new ConditionExtractRequestDto(SESSION_ID, "  원문 ",
				List.of("PHOTO_FOCUS", "REST_OFTEN", "PHOTO_FOCUS")));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"{\"sessionId\":\"" + SESSION_ID + "\"}",
			"{\"sessionId\":\"" + SESSION_ID + "\",\"quickAnswers\":null,\"userText\":null}",
			"{\"sessionId\":\"" + SESSION_ID + "\",\"quickAnswers\":[]}"})
	@DisplayName("AC-C4·C5 sessionId 만 / quickAnswers null·[] / userText null 은 모두 같은 빈 요청으로 전달된다")
	void emptyInputsAreNormalized(String body) throws Exception {
		givenServiceReturns(new ConditionExtractResponseDto(responseOf(null, null), false));

		MvcResult result = postExtract(body, TOKEN);

		ApiJson.successData(result, 200);
		verify(sessionRefineService).extractAndSave(new ConditionExtractRequestDto(SESSION_ID, null, List.of()));
	}

	@Test
	@DisplayName("AC-C6 정의되지 않은 필드(userId, themeId)는 무시하고 200, 요청 DTO 에는 3필드만 있다")
	void ignoresUnknownFields() throws Exception {
		givenServiceReturns(new ConditionExtractResponseDto(responseOf(null, null), false));
		String body = "{\"sessionId\":\"" + SESSION_ID + "\",\"userId\":\"someone-else\",\"themeId\":999,"
				+ "\"quickAnswers\":[\"SKIP_TODAY\"]}";

		MvcResult result = postExtract(body, TOKEN);

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(data.has("userId")).isFalse();
		verify(sessionRefineService).extractAndSave(new ConditionExtractRequestDto(SESSION_ID, null,
				List.of("SKIP_TODAY")));
	}

	// ---- 400

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"{}", "{\"sessionId\":null}", "{\"sessionId\":\"\"}", "{\"sessionId\":\"   \"}",
			"{\"userText\":\"텍스트\",\"quickAnswers\":[\"PHOTO_FOCUS\"]}"})
	@DisplayName("AC-G4 sessionId 가 없거나 null·빈·공백이면 400 INVALID_REQUEST, 메시지에 sessionId 포함, 서비스 미호출")
	void rejectsMissingSessionId(String body) throws Exception {
		MvcResult result = postExtract(body, TOKEN);

		JsonNode error = ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertThat(error.get("message").stringValue()).contains("sessionId");
		assertThat(error.get("code").stringValue()).isEqualTo(contractNode(REFINE_CONTRACT,
				"/responses/400/sessionIdMissing/error/code").stringValue());
		verifyNoInteractions(sessionRefineService, sessionConditionService);
	}

	@Test
	@DisplayName("AC-G6·L4 quickAnswers 에 null 원소가 있어도 요청 변환은 성공하고(400 판단은 서비스) 서비스의 INVALID_REQUEST 는 계약 기본 문구의 400 이 된다")
	void nullChipElementReachesServiceWhichRejects() throws Exception {
		given(sessionRefineService.extractAndSave(any(ConditionExtractRequestDto.class)))
				.willThrow(new BusinessException(ErrorCode.INVALID_REQUEST));

		MvcResult result = postExtract("{\"sessionId\":\"" + SESSION_ID + "\",\"quickAnswers\":[\"PHOTO_FOCUS\",null]}",
				TOKEN);

		ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, REFINE_CONTRACT,
				"/responses/400/invalidValue");
		verify(sessionRefineService).extractAndSave(new ConditionExtractRequestDto(SESSION_ID, null,
				Arrays.asList("PHOTO_FOCUS", null)));
	}

	@Test
	@DisplayName("AC-G8 body 가 없으면 400")
	void rejectsMissingBody() throws Exception {
		MvcResult result = mockMvc.perform(post(EXTRACT_URL).contentType(MediaType.APPLICATION_JSON)
				.header(HttpHeaders.AUTHORIZATION, JwtTestSupport.bearer(TOKEN))).andReturn();

		ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		verifyNoInteractions(sessionRefineService);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"{", "{\"sessionId\":", "not json", "[]",
			"{\"sessionId\":\"" + SESSION_ID + "\",\"quickAnswers\":{\"a\":1}}",
			"{\"sessionId\":\"" + SESSION_ID + "\",\"quickAnswers\":\"PHOTO_FOCUS\"}",
			"{\"sessionId\":\"" + SESSION_ID + "\",\"userText\":{\"a\":1}}",
			"{\"sessionId\":{\"a\":1}}"})
	@DisplayName("AC-G8 깨진 JSON·배열이 아닌 quickAnswers·객체인 userText 는 400 INVALID_REQUEST, 서비스 미호출")
	void rejectsMalformedBodies(String body) throws Exception {
		MvcResult result = postExtract(body, TOKEN);

		ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		verifyNoInteractions(sessionRefineService);
	}

	@Test
	@DisplayName("AC-G8 Content-Type 이 text/plain 이면 415 UNSUPPORTED_MEDIA_TYPE")
	void rejectsNonJsonContentType() throws Exception {
		MvcResult result = mockMvc.perform(post(EXTRACT_URL).contentType(MediaType.TEXT_PLAIN)
				.content("{\"sessionId\":\"" + SESSION_ID + "\"}")
				.header(HttpHeaders.AUTHORIZATION, JwtTestSupport.bearer(TOKEN))).andReturn();

		ApiJson.error(result, ErrorCode.UNSUPPORTED_MEDIA_TYPE);
		verifyNoInteractions(sessionRefineService);
	}

	// ---- 401

	@Test
	@DisplayName("AC-G1·L4 토큰이 없으면 401 UNAUTHORIZED(계약 기본 문구), WWW-Authenticate: Bearer, 서비스 미호출")
	void withoutTokenIsUnauthorized() throws Exception {
		MvcResult result = postExtract("{\"sessionId\":\"" + SESSION_ID + "\"}", null);

		ContractAssertions.assertContractError(result, ErrorCode.UNAUTHORIZED, REFINE_CONTRACT, "/responses/401");
		assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
		verifyNoInteractions(sessionRefineService, sessionConditionService);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-G1 만료·위조 토큰도 401 이고 서비스를 호출하지 않는다")
	void badTokensAreUnauthorized(String description, String token) throws Exception {
		MvcResult result = postExtract("{\"sessionId\":\"" + SESSION_ID + "\"}", token);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		verifyNoInteractions(sessionRefineService);
	}

	@Test
	@DisplayName("AC-G1 X-User-Id 헤더만으로는 401 (사칭 방지)")
	void userIdHeaderAloneIsUnauthorized() throws Exception {
		MvcResult result = mockMvc.perform(post(EXTRACT_URL).contentType(MediaType.APPLICATION_JSON)
				.content("{\"sessionId\":\"" + SESSION_ID + "\"}").header("X-User-Id", USER_ID)).andReturn();

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		verifyNoInteractions(sessionRefineService);
	}

	@Test
	@DisplayName("AC-G7 토큰 없음 + 잘못된 body 는 400 이 아니라 401 이다")
	void unauthorizedTakesPrecedenceOverValidation() throws Exception {
		MvcResult result = postExtract("{}", null);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		verifyNoInteractions(sessionRefineService);
	}

	// ---- 403 · 404 변환

	@Test
	@DisplayName("AC-G2·L4 서비스의 FORBIDDEN 은 403, data=null, 계약 기본 문구")
	void mapsForbidden() throws Exception {
		given(sessionRefineService.extractAndSave(any(ConditionExtractRequestDto.class)))
				.willThrow(new BusinessException(ErrorCode.FORBIDDEN));

		MvcResult result = postExtract("{\"sessionId\":\"" + SESSION_ID + "\"}", TOKEN);

		ContractAssertions.assertContractError(result, ErrorCode.FORBIDDEN, REFINE_CONTRACT, "/responses/403");
		ContractAssertions.assertNoLeak(result, TOKEN);
	}

	@Test
	@DisplayName("AC-G3·L4 서비스의 SESSION_NOT_FOUND 는 404, 계약 기본 문구")
	void mapsSessionNotFound() throws Exception {
		given(sessionRefineService.extractAndSave(any(ConditionExtractRequestDto.class)))
				.willThrow(new BusinessException(ErrorCode.SESSION_NOT_FOUND));

		MvcResult result = postExtract("{\"sessionId\":\"" + SESSION_ID + "\"}", TOKEN);

		ContractAssertions.assertContractError(result, ErrorCode.SESSION_NOT_FOUND, REFINE_CONTRACT,
				"/responses/404");
	}

	@Test
	@DisplayName("AC-H5 서비스의 예상 밖 RuntimeException 은 500 INTERNAL_ERROR(기본 메시지)이고 예외 메시지를 노출하지 않는다")
	void unexpectedExceptionIsInternalError() throws Exception {
		given(sessionRefineService.extractAndSave(any(ConditionExtractRequestDto.class)))
				.willThrow(new RuntimeException("db password leaked"));

		MvcResult result = postExtract("{\"sessionId\":\"" + SESSION_ID + "\"}", TOKEN);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INTERNAL_ERROR);
		assertThat(ApiJson.bodyText(result)).doesNotContain("db password leaked");
	}
}
