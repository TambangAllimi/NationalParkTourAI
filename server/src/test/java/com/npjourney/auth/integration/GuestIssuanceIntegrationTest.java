package com.npjourney.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.exception.ErrorCode;
import java.time.Duration;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

@DisplayName("USR-01 게스트 발급 (통합: 실제 Security·PostgreSQL)")
class GuestIssuanceIntegrationTest extends AuthIntegrationTestSupport {

	@Test
	@DisplayName("AC-A1 토큰 없이 호출하면 201, data 키는 userId·guest·accessToken 뿐이고 DB 에 게스트 행이 생긴다")
	void issuesGuestWithoutToken() throws Exception {
		MvcResult result = postGuest(null);

		JsonNode data = ApiJson.successData(result, 201);
		assertThat(ApiJson.keys(data)).isEqualTo(Set.of("accessToken", "guest", "userId"));
		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.contractKeys("auth.guest.json", "/responses/201/data"));
		assertThat(data.get("guest").booleanValue()).isTrue();
		String userId = data.get("userId").stringValue();
		assertThat(UUID.fromString(userId)).hasToString(userId);
		Map<String, Object> row = userRow(userId);
		assertThat(row).isNotNull();
		assertThat(row.get("is_guest")).isEqualTo(true);
		assertThat(row.get("login_id")).isNull();
		assertThat(row.get("password_hash")).isNull();
	}

	@Test
	@DisplayName("AC-A2 accessToken 은 alg=HS256, sub=userId, guest=true, exp-iat=설정 TTL(분)이다")
	void tokenCarriesExpectedClaims() throws Exception {
		JsonNode data = ApiJson.successData(postGuest(null), 201);

		Jwt jwt = JwtTestSupport.decode(data.get("accessToken").stringValue());

		assertThat(jwt.getHeaders().get("alg")).isEqualTo("HS256");
		assertThat(jwt.getSubject()).isEqualTo(data.get("userId").stringValue());
		assertThat(jwt.getClaimAsBoolean("guest")).isTrue();
		assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt()))
				.isEqualTo(Duration.ofMinutes(JwtTestSupport.TTL_MINUTES));
	}

	@Test
	@DisplayName("AC-A3 두 번 호출하면 서로 다른 userId 와 토큰이 나온다(멱등 아님)")
	void everyCallCreatesNewGuest() throws Exception {
		JsonNode first = ApiJson.successData(postGuest(null), 201);
		JsonNode second = ApiJson.successData(postGuest(null), 201);

		assertThat(second.get("userId").stringValue()).isNotEqualTo(first.get("userId").stringValue());
		assertThat(second.get("accessToken").stringValue()).isNotEqualTo(first.get("accessToken").stringValue());
		assertThat(userRow(first.get("userId").stringValue())).isNotNull();
		assertThat(userRow(second.get("userId").stringValue())).isNotNull();
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-A4 만료·위조 토큰이 Authorization 에 붙어 있어도 201 (공개 경로는 토큰을 무시한다)")
	void ignoresExpiredOrForgedToken(String description, String token) throws Exception {
		MvcResult result = postGuest(JwtTestSupport.bearer(token));

		ApiJson.successData(result, 201);
	}

	@Test
	@DisplayName("AC-A4 Bearer 형식이 아닌 Authorization 헤더(Basic)가 붙어 있어도 201")
	void ignoresNonBearerAuthorizationHeader() throws Exception {
		MvcResult result = postGuest("Basic dXNlcjpwYXNz");

		ApiJson.successData(result, 201);
	}

	@Test
	@DisplayName("AC-A5 응답 본문에 password, passwordHash, loginId 문자열이 없다")
	void responseHasNoCredentialFields() throws Exception {
		MvcResult result = postGuest(null);

		ApiJson.successData(result, 201);
		assertThat(ApiJson.bodyText(result)).doesNotContain("password", "passwordHash", "loginId");
	}

	@Test
	@DisplayName("AC-F6 GET /users/guest 는 공개 규칙(POST)에 걸리지 않아 토큰 없이는 401 이다")
	void getMethodOnGuestPathIsNotPublic() throws Exception {
		MvcResult result = getWith(GUEST_URL, null);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
	}
}
