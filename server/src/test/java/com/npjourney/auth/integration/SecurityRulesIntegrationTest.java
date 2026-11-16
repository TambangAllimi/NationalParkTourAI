package com.npjourney.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.npjourney.auth.security.JwtCurrentUserProvider;
import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.user.entity.AppUser;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.security.core.userdetails.UserDetailsService;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

@DisplayName("SecurityConfig·JwtCurrentUserProvider (통합: 실제 필터 체인)")
class SecurityRulesIntegrationTest extends AuthIntegrationTestSupport {

	private static final String OWNED_URL = "/api/v1/test/owned/";
	private static final String ADMIN_IMPORT_URL = "/api/v1/admin/places/import";
	private static final String UNMAPPED_PROTECTED_URL = "/api/v1/not-a-real-endpoint";

	@Autowired
	ApplicationContext context;

	/** 토큰 없이 접근하면 401 이어야 하는 보호 경로(GET). */
	static Stream<Arguments> protectedGetPaths() {
		return Stream.of(
				Arguments.of(ME_URL),
				Arguments.of(PROTECTED_PROBE_URL),
				Arguments.of("/api/v1/places/local"),
				Arguments.of("/actuator/info"),
				Arguments.of(UNMAPPED_PROTECTED_URL));
	}

	/** 토큰 없이 접근할 수 있어야 하는 공개 GET 경로. 401·403 이 아니어야 한다(구현 전 슬라이스는 404 일 수 있다). */
	static Stream<Arguments> publicGetPaths() {
		return Stream.of(
				Arguments.of("/api/v1/themes"),
				Arguments.of("/api/v1/themes/1"),
				Arguments.of("/api/v1/places/PARK_COURSE/1"),
				Arguments.of("/actuator/health"));
	}

	// ---- AC-F1 401 형식

	@ParameterizedTest(name = "[{index}] GET {0}")
	@MethodSource("protectedGetPaths")
	@DisplayName("AC-F1·F7 토큰 없이 보호 경로를 호출하면 401 JSON(UNAUTHORIZED)과 WWW-Authenticate: Bearer 헤더 (매핑 없는 경로도 404 가 아니다)")
	void protectedPathWithoutTokenIsUnauthorizedJson(String url) throws Exception {
		MvcResult result = getWith(url, null);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
		assertThat(ApiJson.body(result)).isEqualTo(ApiJson.contract("auth.error.json").at("/responses/401/body"));
	}

	@Test
	@DisplayName("AC-F7 토큰 없이 POST /admin/places/import 는 401")
	void adminPathWithoutTokenIsUnauthorized() throws Exception {
		MvcResult result = mockMvc.perform(post(ADMIN_IMPORT_URL)).andReturn();

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
	}

	@Test
	@DisplayName("AC-F7 유효한 회원 토큰이어도 POST /admin/places/import 는 403 FORBIDDEN JSON(denyAll)")
	void adminPathIsDeniedForMember() throws Exception {
		AppUser member = insertMember(uniqueLoginId(), PASSWORD);

		MvcResult result = mockMvc.perform(withBearer(post(ADMIN_IMPORT_URL), memberToken(member.getUserId())))
				.andReturn();

		ApiJson.errorWithDefaultMessage(result, ErrorCode.FORBIDDEN);
		assertThat(ApiJson.body(result)).isEqualTo(ApiJson.contract("auth.error.json").at("/responses/403/body"));
	}

	@Test
	@DisplayName("AC-F7 게스트 토큰으로도 관리자 경로는 403 FORBIDDEN")
	void adminPathIsDeniedForGuest() throws Exception {
		AppUser guest = insertGuest();

		MvcResult result = mockMvc.perform(withBearer(post(ADMIN_IMPORT_URL), guestToken(guest.getUserId())))
				.andReturn();

		ApiJson.errorWithDefaultMessage(result, ErrorCode.FORBIDDEN);
	}

	// ---- AC-F2, F3, F4 만료·위조·형식

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-F2·F3 만료(시계 오차 0초)·위조·변조·alg=none·HS512·깨진 토큰은 보호 경로에서 모두 같은 401 UNAUTHORIZED")
	void expiredOrForgedTokenIsUnauthorizedOnProtectedPath(String description, String token) throws Exception {
		MvcResult result = getWith(PROTECTED_PROBE_URL, JwtTestSupport.bearer(token));

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		assertThat(ApiJson.body(result)).isEqualTo(ApiJson.contract("auth.error.json").at("/responses/401/body"));
		assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
	}

	@ParameterizedTest(name = "[{index}] Authorization=\"{0}\"")
	@ValueSource(strings = {"Bearer", "Bearer ", "bearer", "Token abc", "Basic dXNlcjpwYXNzd29yZA=="})
	@DisplayName("AC-F4 값 없는 Bearer, Bearer 가 아닌 스킴(Basic 포함)은 보호 경로에서 401")
	void malformedAuthorizationHeaderIsUnauthorized(String header) throws Exception {
		MvcResult result = getWith(PROTECTED_PROBE_URL, header);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
	}

	// ---- AC-F5 사칭 방지, G6 회귀

	@Test
	@DisplayName("AC-F5 X-User-Id 헤더만으로는 보호 경로에 접근할 수 없다(401)")
	void xUserIdHeaderDoesNotAuthenticate() throws Exception {
		MvcResult onProbe = mockMvc.perform(get(PROTECTED_PROBE_URL).header("X-User-Id", "someone-else")).andReturn();
		MvcResult onMe = mockMvc.perform(get(ME_URL).header("X-User-Id", "someone-else")).andReturn();

		ApiJson.errorWithDefaultMessage(onProbe, ErrorCode.UNAUTHORIZED);
		ApiJson.errorWithDefaultMessage(onMe, ErrorCode.UNAUTHORIZED);
	}

	@Test
	@DisplayName("AC-F5 CurrentUserProvider 빈은 JwtCurrentUserProvider 하나뿐이고 StubCurrentUserProvider 클래스는 사라졌다")
	void onlyJwtCurrentUserProviderExists() {
		Map<String, CurrentUserProvider> providers = context.getBeansOfType(CurrentUserProvider.class);

		assertThat(providers).hasSize(1);
		assertThat(providers.values()).allSatisfy(provider -> assertThat(provider).isInstanceOf(JwtCurrentUserProvider.class));
		assertThatThrownBy(() -> Class.forName("com.npjourney.common.security.StubCurrentUserProvider"))
				.isInstanceOf(ClassNotFoundException.class);
	}

	@Test
	@DisplayName("AC-G6 JwtDecoder 빈이 있어 기본 UserDetailsService(generated security password)가 만들어지지 않는다")
	void noDefaultUserDetailsService() {
		assertThat(context.getBeanNamesForType(UserDetailsService.class)).isEmpty();
	}

	@Test
	@DisplayName("세션은 STATELESS: 로그인 응답에 세션 쿠키(Set-Cookie)가 없다")
	void sessionIsStateless() throws Exception {
		String loginId = uniqueLoginId();
		insertMember(loginId, PASSWORD);

		MvcResult result = login(loginId, PASSWORD, null);

		assertThat(result.getResponse().getStatus()).isEqualTo(200);
		assertThat(result.getResponse().getHeaders(HttpHeaders.SET_COOKIE)).isEmpty();
	}

	// ---- AC-F6, F11 공개 경로

	@Test
	@DisplayName("AC-F6 토큰 없이 POST /auth/login·/auth/signup 에 빈 body 를 보내면 401 이 아니라 400")
	void authPublicEndpointsRejectEmptyBodyWith400() throws Exception {
		MvcResult login = loginRaw("", null);
		MvcResult signup = signupRaw("", null);

		ApiJson.error(login, ErrorCode.INVALID_REQUEST);
		ApiJson.error(signup, ErrorCode.INVALID_REQUEST);
	}

	@Test
	@DisplayName("AC-F6 토큰 없이 POST /users/guest 는 201")
	void guestEndpointIsPublic() throws Exception {
		ApiJson.successData(postGuest(null), 201);
	}

	@ParameterizedTest(name = "[{index}] GET {0}")
	@MethodSource("publicGetPaths")
	@DisplayName("AC-F6 공개 GET 경로는 토큰 없이 401·403 이 아니다")
	void publicGetPathsDoNotRequireToken(String url) throws Exception {
		MvcResult result = getWith(url, null);

		assertThat(result.getResponse().getStatus()).isNotIn(401, 403);
	}

	@Test
	@DisplayName("AC-F6 GET /actuator/health 는 토큰 없이 200")
	void healthIsOkWithoutToken() throws Exception {
		MvcResult result = getWith("/actuator/health", null);

		assertThat(result.getResponse().getStatus()).isEqualTo(200);
	}

	@Test
	@DisplayName("AC-F6 GET /places/local(PLC-01)은 세그먼트 1개라 공개 규칙(/places/*/*)에 걸리지 않고 401")
	void placesLocalIsNotCoveredByPublicPlaceRule() throws Exception {
		MvcResult result = getWith("/api/v1/places/local", null);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-F11 만료·위조 토큰이 붙어도 공개 GET 경로(themes, places, health)는 401 이 아니라 정상 처리된다")
	void publicGetPathsIgnoreBadTokens(String description, String token) throws Exception {
		publicGetPaths().map(arguments -> (String) arguments.get()[0]).forEach(url -> {
			try {
				MvcResult result = getWith(url, JwtTestSupport.bearer(token));
				assertThat(result.getResponse().getStatus()).as("GET %s with %s", url, description).isNotIn(401, 403);
			}
			catch (Exception e) {
				throw new IllegalStateException(e);
			}
		});
	}

	// ---- AC-F12 유효 토큰

	@Test
	@DisplayName("AC-F12 유효한 게스트 토큰과 회원 토큰 모두 probe(protected)에서 200 이고 sub·guest 를 CurrentUser 로 돌려준다")
	void validTokensReachProtectedPath() throws Exception {
		AppUser guest = insertGuest();
		AppUser member = insertMember(uniqueLoginId(), PASSWORD);

		JsonNode guestData = ApiJson.successData(getWith(PROTECTED_PROBE_URL,
				JwtTestSupport.bearer(guestToken(guest.getUserId()))), 200);
		JsonNode memberData = ApiJson.successData(getWith(PROTECTED_PROBE_URL,
				JwtTestSupport.bearer(memberToken(member.getUserId()))), 200);

		assertThat(guestData.get("userId").stringValue()).isEqualTo(guest.getUserId());
		assertThat(guestData.get("guest").booleanValue()).isTrue();
		assertThat(memberData.get("userId").stringValue()).isEqualTo(member.getUserId());
		assertThat(memberData.get("guest").booleanValue()).isFalse();
	}

	// ---- AC-F8, F10 소유권

	@Test
	@DisplayName("AC-F8 USR-01 로 만든 사용자 A 의 토큰: 자기 userId 경로는 200, B 의 userId 경로는 403 FORBIDDEN JSON")
	void ownerCheckThroughIssuedTokens() throws Exception {
		JsonNode a = ApiJson.successData(postGuest(null), 201);
		JsonNode b = ApiJson.successData(postGuest(null), 201);
		String bearerA = JwtTestSupport.bearer(a.get("accessToken").stringValue());

		MvcResult own = getWith(OWNED_URL + a.get("userId").stringValue(), bearerA);
		MvcResult others = getWith(OWNED_URL + b.get("userId").stringValue(), bearerA);

		assertThat(ApiJson.successData(own, 200).stringValue()).isEqualTo(a.get("userId").stringValue());
		ApiJson.errorWithDefaultMessage(others, ErrorCode.FORBIDDEN);
		assertThat(ApiJson.body(others)).isEqualTo(ApiJson.contract("auth.error.json").at("/responses/403/body"));
	}

	@Test
	@DisplayName("AC-F10 두 사용자의 토큰을 바꿔 쓰면 각각 403, 게스트·회원 모두 같은 규칙을 따른다")
	void swappedTokensAreForbidden() throws Exception {
		AppUser guest = insertGuest();
		AppUser member = insertMember(uniqueLoginId(), PASSWORD);
		String guestBearer = JwtTestSupport.bearer(guestToken(guest.getUserId()));
		String memberBearer = JwtTestSupport.bearer(memberToken(member.getUserId()));

		ApiJson.errorWithDefaultMessage(getWith(OWNED_URL + member.getUserId(), guestBearer), ErrorCode.FORBIDDEN);
		ApiJson.errorWithDefaultMessage(getWith(OWNED_URL + guest.getUserId(), memberBearer), ErrorCode.FORBIDDEN);
		ApiJson.successData(getWith(OWNED_URL + guest.getUserId(), guestBearer), 200);
		ApiJson.successData(getWith(OWNED_URL + member.getUserId(), memberBearer), 200);
	}

	@Test
	@DisplayName("AC-F8 토큰 없이 소유권 probe 를 호출하면 403 이 아니라 401")
	void ownedProbeWithoutTokenIsUnauthorized() throws Exception {
		MvcResult result = getWith(OWNED_URL + "someone", null);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
	}

	@Test
	@DisplayName("AC-F5 서명 변조로 sub 를 바꾼 토큰으로 남의 리소스에 접근할 수 없다(401)")
	void tamperedSubjectCannotImpersonate() throws Exception {
		AppUser attacker = insertGuest();
		AppUser victim = insertGuest();
		String tampered = JwtTestSupport.tokenWithTamperedSubject(guestToken(attacker.getUserId()), victim.getUserId());

		MvcResult result = getWith(OWNED_URL + victim.getUserId(), JwtTestSupport.bearer(tampered));

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
	}

	@Test
	@DisplayName("AC-F11 공개 POST /auth/login 에 Basic 헤더가 붙어도 토큰으로 해석하지 않고 정상 처리한다")
	void loginIgnoresBasicHeader() throws Exception {
		String loginId = uniqueLoginId();
		insertMember(loginId, PASSWORD);

		MvcResult result = mockMvc.perform(post(LOGIN_URL).contentType(MediaType.APPLICATION_JSON)
				.header(HttpHeaders.AUTHORIZATION, "Basic dXNlcjpwYXNz").content(json(loginId, PASSWORD))).andReturn();

		ApiJson.successData(result, 200);
	}
}
