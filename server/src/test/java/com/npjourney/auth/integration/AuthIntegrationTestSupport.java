package com.npjourney.auth.integration;

import static com.npjourney.auth.support.JwtTestSupport.bearer;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.npjourney.TestcontainersConfiguration;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.dto.ApiResultDto;
import com.npjourney.common.security.CurrentUser;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.repository.AppUserRepository;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import tools.jackson.databind.json.JsonMapper;

/**
 * auth 통합 테스트 공통 설정. 실제 PostgreSQL(Testcontainers)·실제 SecurityConfig·실제 Flyway 스키마로 전체 흐름을 검증한다.
 *
 * <p>테스트 간 격리: {@code @Transactional} 롤백에 의존하지 않고 테스트마다 고유한 loginId 와 새 userId 를 쓴다.
 * 로그인·내 정보 테스트의 사전 데이터는 가입 API 가 아니라 Repository 로 직접 만들어, 한 기능의 결함이 다른 기능의
 * 테스트 실패로 번지지 않게 한다. 정상 토큰도 서버가 아니라 {@link JwtTestSupport} 로 만든다.
 */
@SpringBootTest
@ActiveProfiles("fake")
@AutoConfigureMockMvc
@Import({TestcontainersConfiguration.class, AuthIntegrationTestSupport.ProbeController.class})
abstract class AuthIntegrationTestSupport {

	static final String PASSWORD = "Passw0rd!";
	static final String GUEST_URL = "/api/v1/users/guest";
	static final String SIGNUP_URL = "/api/v1/auth/signup";
	static final String LOGIN_URL = "/api/v1/auth/login";
	static final String ME_URL = "/api/v1/auth/me";
	static final String PROTECTED_PROBE_URL = "/api/v1/test/protected";

	private static final JsonMapper MAPPER = JsonMapper.builder().build();

	@Autowired
	MockMvc mockMvc;
	@Autowired
	JdbcTemplate jdbc;
	@Autowired
	AppUserRepository appUserRepository;
	@Autowired
	PasswordEncoder passwordEncoder;

	/**
	 * 소유권 확인용 probe. 테스트 소스에만 존재하며 static 중첩 클래스라 컴포넌트 스캔에 잡히지 않고 @Import 로만 등록된다.
	 */
	@RestController
	@RequestMapping("/api/v1/test")
	public static class ProbeController {

		private final CurrentUserProvider currentUserProvider;

		ProbeController(CurrentUserProvider currentUserProvider) {
			this.currentUserProvider = currentUserProvider;
		}

		@GetMapping("/protected")
		public ApiResultDto<CurrentUser> protectedPath() {
			return ApiResultDto.ok(currentUserProvider.require());
		}

		@GetMapping("/owned/{ownerUserId}")
		public ApiResultDto<String> owned(@PathVariable String ownerUserId) {
			currentUserProvider.assertOwner(ownerUserId);
			return ApiResultDto.ok(ownerUserId);
		}
	}

	/** 20자 이하의 고유 loginId(u + 무작위 hex 8자). */
	static String uniqueLoginId() {
		return "u" + UUID.randomUUID().toString().replace("-", "").substring(0, 8);
	}

	static String json(String loginId, String password) {
		return MAPPER.writeValueAsString(Map.of("loginId", loginId, "password", password));
	}

	/** Repository 로 직접 만든 게스트(USR-01 을 거치지 않는다). */
	AppUser insertGuest() {
		return appUserRepository.save(AppUser.createGuest(UUID.randomUUID().toString()));
	}

	/** Repository 로 직접 만든 회원. loginId 는 호출자가 소문자 값을 넘긴다. */
	AppUser insertMember(String lowerCaseLoginId, String rawPassword) {
		return appUserRepository.save(AppUser.createMember(UUID.randomUUID().toString(), lowerCaseLoginId,
				passwordEncoder.encode(rawPassword)));
	}

	String guestToken(String userId) {
		return JwtTestSupport.validToken(userId, true);
	}

	String memberToken(String userId) {
		return JwtTestSupport.validToken(userId, false);
	}

	MvcResult postGuest(String authorizationOrNull) throws Exception {
		return mockMvc.perform(withAuthorization(post(GUEST_URL), authorizationOrNull)).andReturn();
	}

	MvcResult signup(String loginId, String password, String bearerTokenOrNull) throws Exception {
		return signupRaw(json(loginId, password), bearerTokenOrNull);
	}

	MvcResult signupRaw(String body, String bearerTokenOrNull) throws Exception {
		return mockMvc.perform(withBearer(post(SIGNUP_URL), bearerTokenOrNull)
				.contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
	}

	MvcResult login(String loginId, String password, String bearerTokenOrNull) throws Exception {
		return loginRaw(json(loginId, password), bearerTokenOrNull);
	}

	MvcResult loginRaw(String body, String bearerTokenOrNull) throws Exception {
		return mockMvc.perform(withBearer(post(LOGIN_URL), bearerTokenOrNull)
				.contentType(MediaType.APPLICATION_JSON).content(body)).andReturn();
	}

	MvcResult me(String bearerTokenOrNull) throws Exception {
		return mockMvc.perform(withBearer(get(ME_URL), bearerTokenOrNull)).andReturn();
	}

	MvcResult getWith(String url, String authorizationOrNull) throws Exception {
		return mockMvc.perform(withAuthorization(get(url), authorizationOrNull)).andReturn();
	}

	static MockHttpServletRequestBuilder withBearer(MockHttpServletRequestBuilder request, String tokenOrNull) {
		return tokenOrNull == null ? request : request.header(HttpHeaders.AUTHORIZATION, bearer(tokenOrNull));
	}

	static MockHttpServletRequestBuilder withAuthorization(MockHttpServletRequestBuilder request,
			String headerValueOrNull) {
		return headerValueOrNull == null ? request : request.header(HttpHeaders.AUTHORIZATION, headerValueOrNull);
	}

	/** app_user 의 한 행(없으면 null). 컬럼: is_guest, login_id, password_hash. */
	Map<String, Object> userRow(String userId) {
		List<Map<String, Object>> rows = jdbc.queryForList(
				"select user_id, is_guest, login_id, password_hash from app_user where user_id = ?", userId);
		return rows.isEmpty() ? null : rows.get(0);
	}

	/** login_id 로 찾은 행 수(정규화된 소문자 값으로 조회). */
	int countByLoginId(String lowerCaseLoginId) {
		Integer count = jdbc.queryForObject("select count(*) from app_user where login_id = ?", Integer.class,
				lowerCaseLoginId);
		return count == null ? 0 : count;
	}

	int countUsers() {
		Integer count = jdbc.queryForObject("select count(*) from app_user", Integer.class);
		return count == null ? 0 : count;
	}
}
