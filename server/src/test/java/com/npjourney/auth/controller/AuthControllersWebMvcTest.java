package com.npjourney.auth.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.npjourney.auth.dto.AuthMeResponseDto;
import com.npjourney.auth.dto.AuthResponseDto;
import com.npjourney.auth.dto.AuthSignupRequestDto;
import com.npjourney.auth.security.JwtCurrentUserProvider;
import com.npjourney.auth.service.AuthService;
import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.config.SecurityConfig;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.exception.GlobalExceptionHandler;
import com.npjourney.session.service.SessionConditionService;
import com.npjourney.user.controller.UserController;
import com.npjourney.user.dto.GuestSessionResponseDto;
import com.npjourney.user.service.UserProfileService;
import com.npjourney.user.service.UserService;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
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
 * 컨트롤러 슬라이스: 서비스는 mock 이고 SecurityConfig·GlobalExceptionHandler·JwtCurrentUserProvider 는 실제다.
 * 요청 변환, 상태 코드, 응답 형식, 검증 400, 공개·보호 경로, 서비스로 넘기는 callerUserId 를 확인한다.
 */
@WebMvcTest({AuthController.class, UserController.class})
@Import({SecurityConfig.class, GlobalExceptionHandler.class, JwtCurrentUserProvider.class})
@DisplayName("AuthController·UserController 슬라이스 (실제 SecurityConfig, 서비스 mock)")
class AuthControllersWebMvcTest {

	private static final String USER_ID = "0b9f1c3e-6d52-4f0e-9c1a-2f6e8b7a41d3";
	private static final String VALID_BODY = "{\"loginId\":\"alice01\",\"password\":\"Passw0rd!\"}";

	@Autowired
	MockMvc mockMvc;
	@MockitoBean
	AuthService authService;
	@MockitoBean
	UserService userService;
	@MockitoBean
	UserProfileService userProfileService;
	@MockitoBean
	SessionConditionService sessionConditionService;

	private MvcResult postJson(String url, String body, String tokenOrNull) throws Exception {
		var request = post(url).contentType(MediaType.APPLICATION_JSON).content(body);
		if (tokenOrNull != null) {
			request.header(HttpHeaders.AUTHORIZATION, JwtTestSupport.bearer(tokenOrNull));
		}
		return mockMvc.perform(request).andReturn();
	}

	// ---- USR-01

	@Test
	@DisplayName("USR-01 body·토큰 없이 POST /users/guest → 201 과 {userId, guest, accessToken} (계약 키와 일치)")
	void createsGuestWith201() throws Exception {
		given(userService.createGuest()).willReturn(new GuestSessionResponseDto(USER_ID, true, "guest.jwt"));

		MvcResult result = mockMvc.perform(post("/api/v1/users/guest")).andReturn();

		JsonNode data = ApiJson.successData(result, 201);
		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.contractKeys("auth.guest.json", "/responses/201/data"));
		assertThat(data.get("userId").stringValue()).isEqualTo(USER_ID);
		assertThat(data.get("guest").booleanValue()).isTrue();
		assertThat(data.get("accessToken").stringValue()).isEqualTo("guest.jwt");
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-A4 만료·위조 토큰이 붙어도 POST /users/guest 는 201 (토큰 무시)")
	void guestEndpointIgnoresBadTokens(String description, String token) throws Exception {
		given(userService.createGuest()).willReturn(new GuestSessionResponseDto(USER_ID, true, "guest.jwt"));

		MvcResult result = mockMvc.perform(post("/api/v1/users/guest")
				.header(HttpHeaders.AUTHORIZATION, JwtTestSupport.bearer(token))).andReturn();

		ApiJson.successData(result, 201);
	}

	// ---- AUTH-01

	@Test
	@DisplayName("AUTH-01 토큰 없이 가입하면 201 이고 서비스에는 callerUserId=null 로 넘긴다")
	void signupWithoutTokenPassesNullCaller() throws Exception {
		given(authService.signup(any(AuthSignupRequestDto.class), isNull()))
				.willReturn(new AuthResponseDto(USER_ID, false, "alice01", "member.jwt"));

		MvcResult result = postJson("/api/v1/auth/signup", VALID_BODY, null);

		JsonNode data = ApiJson.successData(result, 201);
		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.contractKeys("auth.signup.json", "/responses/201/data"));
		assertThat(data.get("loginId").stringValue()).isEqualTo("alice01");
		verify(authService).signup(eq(new AuthSignupRequestDto("alice01", "Passw0rd!")), isNull());
	}

	@Test
	@DisplayName("AUTH-01 유효한 토큰으로 가입하면 서비스에 토큰의 sub 를 callerUserId 로 넘긴다")
	void signupWithTokenPassesSubject() throws Exception {
		given(authService.signup(any(AuthSignupRequestDto.class), eq(USER_ID)))
				.willReturn(new AuthResponseDto(USER_ID, false, "alice01", "member.jwt"));

		MvcResult result = postJson("/api/v1/auth/signup", VALID_BODY, JwtTestSupport.validToken(USER_ID, true));

		ApiJson.successData(result, 201);
		verify(authService).signup(any(AuthSignupRequestDto.class), eq(USER_ID));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-C7 만료·위조 토큰으로 signup 하면 401 UNAUTHORIZED 이고 서비스를 호출하지 않는다")
	void signupWithBadTokenIsUnauthorized(String description, String token) throws Exception {
		MvcResult result = postJson("/api/v1/auth/signup", VALID_BODY, token);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		verifyNoInteractions(authService);
	}

	@Test
	@DisplayName("AC-B5 검증 실패는 400 INVALID_REQUEST 이고 서비스를 호출하지 않으며 메시지에 입력 비밀번호가 없다")
	void signupInvalidBodyIsBadRequest() throws Exception {
		MvcResult result = postJson("/api/v1/auth/signup", "{\"loginId\":\"ab\",\"password\":\"short1\"}", null);

		JsonNode error = ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertThat(error.get("message").stringValue()).contains("loginId").contains("password").doesNotContain("short1");
		verifyNoInteractions(authService);
	}

	@Test
	@DisplayName("AC-B5 Content-Type 이 JSON 이 아니면 415 UNSUPPORTED_MEDIA_TYPE")
	void signupNonJsonIsUnsupportedMediaType() throws Exception {
		MvcResult result = mockMvc.perform(post("/api/v1/auth/signup").contentType(MediaType.TEXT_PLAIN)
				.content(VALID_BODY)).andReturn();

		ApiJson.error(result, ErrorCode.UNSUPPORTED_MEDIA_TYPE);
	}

	@Test
	@DisplayName("AC-B5 깨진 JSON·빈 body 는 400 INVALID_REQUEST")
	void signupBrokenJsonIsBadRequest() throws Exception {
		MvcResult broken = postJson("/api/v1/auth/signup", "{\"loginId\":", null);
		MvcResult empty = postJson("/api/v1/auth/signup", "", null);

		ApiJson.error(broken, ErrorCode.INVALID_REQUEST);
		ApiJson.error(empty, ErrorCode.INVALID_REQUEST);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("signupBusinessErrors")
	@DisplayName("서비스의 BusinessException(409/403/404)은 ErrorCode 의 상태·코드를 가진 ApiResultDto JSON 으로 변환된다")
	void signupBusinessErrorsKeepStatusAndCode(ErrorCode code) throws Exception {
		given(authService.signup(any(AuthSignupRequestDto.class), any())).willThrow(new BusinessException(code));

		MvcResult result = postJson("/api/v1/auth/signup", VALID_BODY, null);

		ApiJson.errorWithDefaultMessage(result, code);
	}

	static Stream<ErrorCode> signupBusinessErrors() {
		return Stream.of(ErrorCode.DUPLICATE_LOGIN_ID, ErrorCode.FORBIDDEN, ErrorCode.USER_NOT_FOUND);
	}

	// ---- AUTH-02

	@Test
	@DisplayName("AUTH-02 로그인 성공은 200 (201 아님)")
	void loginReturns200() throws Exception {
		given(authService.login(any())).willReturn(new AuthResponseDto(USER_ID, false, "alice01", "member.jwt"));

		MvcResult result = postJson("/api/v1/auth/login", VALID_BODY, null);

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.contractKeys("auth.login.json", "/responses/200/data"));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-D8 만료·위조 토큰이 붙어도 로그인은 서비스까지 도달해 200 으로 처리된다")
	void loginIgnoresBadTokens(String description, String token) throws Exception {
		given(authService.login(any())).willReturn(new AuthResponseDto(USER_ID, false, "alice01", "member.jwt"));

		MvcResult result = postJson("/api/v1/auth/login", VALID_BODY, token);

		ApiJson.successData(result, 200);
	}

	@Test
	@DisplayName("AC-D3 서비스가 INVALID_CREDENTIALS 를 던지면 401 JSON 이고 AUTH-02 의 400 검증에는 형식 규칙이 없다")
	void loginInvalidCredentialsIs401() throws Exception {
		given(authService.login(any())).willThrow(new BusinessException(ErrorCode.INVALID_CREDENTIALS));

		MvcResult shortCredentials = postJson("/api/v1/auth/login", "{\"loginId\":\"ab\",\"password\":\"x\"}", null);

		ApiJson.errorWithDefaultMessage(shortCredentials, ErrorCode.INVALID_CREDENTIALS);
	}

	@Test
	@DisplayName("AC-D7 로그인 필드 누락·공백·길이 초과는 400 INVALID_REQUEST 이고 서비스를 호출하지 않는다")
	void loginInvalidBodyIsBadRequest() throws Exception {
		MvcResult missing = postJson("/api/v1/auth/login", "{}", null);
		MvcResult blank = postJson("/api/v1/auth/login", "{\"loginId\":\" \",\"password\":\"x\"}", null);
		MvcResult tooLong = postJson("/api/v1/auth/login",
				"{\"loginId\":\"" + "a".repeat(21) + "\",\"password\":\"x\"}", null);

		ApiJson.error(missing, ErrorCode.INVALID_REQUEST);
		ApiJson.error(blank, ErrorCode.INVALID_REQUEST);
		ApiJson.error(tooLong, ErrorCode.INVALID_REQUEST);
		verifyNoInteractions(authService);
	}

	// ---- AUTH-03

	@Test
	@DisplayName("AC-E4 토큰 없이 GET /auth/me 는 401 UNAUTHORIZED 이고 서비스를 호출하지 않는다")
	void meWithoutTokenIsUnauthorized() throws Exception {
		MvcResult result = mockMvc.perform(get("/api/v1/auth/me")).andReturn();

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
		verify(authService, never()).me(any());
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-E5 만료·위조 토큰으로 GET /auth/me 는 401 UNAUTHORIZED")
	void meWithBadTokenIsUnauthorized(String description, String token) throws Exception {
		MvcResult result = mockMvc.perform(get("/api/v1/auth/me")
				.header(HttpHeaders.AUTHORIZATION, JwtTestSupport.bearer(token))).andReturn();

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		verify(authService, never()).me(any());
	}

	@Test
	@DisplayName("AC-E1·E2 유효한 게스트 토큰이면 서비스에 토큰의 sub 를 넘겨 200 과 {userId, guest, loginId:null} 을 돌려준다")
	void meWithGuestTokenReturnsNullLoginId() throws Exception {
		given(authService.me(USER_ID)).willReturn(new AuthMeResponseDto(USER_ID, true, null));

		MvcResult result = mockMvc.perform(get("/api/v1/auth/me")
				.header(HttpHeaders.AUTHORIZATION, JwtTestSupport.bearer(JwtTestSupport.validToken(USER_ID, true))))
				.andReturn();

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(ApiJson.keys(data)).isEqualTo(Set.of("guest", "loginId", "userId"));
		assertThat(data.get("loginId").isNull()).isTrue();
		assertThat(data.get("guest").booleanValue()).isTrue();
	}

	@Test
	@DisplayName("AC-E6 서비스가 USER_NOT_FOUND 를 던지면 404 JSON")
	void meUnknownUserIsNotFound() throws Exception {
		given(authService.me(USER_ID)).willThrow(new BusinessException(ErrorCode.USER_NOT_FOUND));

		MvcResult result = mockMvc.perform(get("/api/v1/auth/me")
				.header(HttpHeaders.AUTHORIZATION, JwtTestSupport.bearer(JwtTestSupport.validToken(USER_ID, false))))
				.andReturn();

		ApiJson.errorWithDefaultMessage(result, ErrorCode.USER_NOT_FOUND);
	}
}
