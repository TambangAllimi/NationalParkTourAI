package com.npjourney.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.user.entity.AppUser;
import java.time.Duration;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

@DisplayName("AUTH-02 로그인 (통합: 실제 Security·PostgreSQL)")
class LoginIntegrationTest extends AuthIntegrationTestSupport {

	@Test
	@DisplayName("AC-D1 올바른 자격이면 200, 가입한 userId·guest=false·loginId 와 새 토큰(sub, guest=false, TTL)을 돌려준다")
	void logsInWithValidCredentials() throws Exception {
		String loginId = uniqueLoginId();
		AppUser member = insertMember(loginId, PASSWORD);

		JsonNode data = ApiJson.successData(login(loginId, PASSWORD, null), 200);

		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.contractKeys("auth.login.json", "/responses/200/data"));
		assertThat(data.get("userId").stringValue()).isEqualTo(member.getUserId());
		assertThat(data.get("guest").booleanValue()).isFalse();
		assertThat(data.get("loginId").stringValue()).isEqualTo(loginId);
		Jwt jwt = JwtTestSupport.decode(data.get("accessToken").stringValue());
		assertThat(jwt.getSubject()).isEqualTo(member.getUserId());
		assertThat(jwt.getClaimAsBoolean("guest")).isFalse();
		assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt()))
				.isEqualTo(Duration.ofMinutes(JwtTestSupport.TTL_MINUTES));
	}

	@Test
	@DisplayName("AC-D1 가입 API 로 만든 계정으로 그대로 로그인할 수 있다(가입→로그인 전체 흐름)")
	void logsInRightAfterSignup() throws Exception {
		String loginId = uniqueLoginId();
		JsonNode signedUp = ApiJson.successData(signup(loginId, PASSWORD, null), 201);

		JsonNode loggedIn = ApiJson.successData(login(loginId, PASSWORD, null), 200);

		assertThat(loggedIn.get("userId").stringValue()).isEqualTo(signedUp.get("userId").stringValue());
		assertThat(loggedIn.get("accessToken").stringValue()).isNotBlank();
	}

	@Test
	@DisplayName("AC-D2 대소문자가 다른 loginId 로도 로그인되고, 비밀번호는 대소문자를 구분한다")
	void loginIdIsCaseInsensitiveButPasswordIsNot() throws Exception {
		String loginId = uniqueLoginId();
		AppUser member = insertMember(loginId, PASSWORD);

		JsonNode data = ApiJson.successData(login(loginId.toUpperCase(), PASSWORD, null), 200);
		MvcResult wrongCase = login(loginId, PASSWORD.toLowerCase(), null);

		assertThat(data.get("userId").stringValue()).isEqualTo(member.getUserId());
		assertThat(data.get("loginId").stringValue()).isEqualTo(loginId);
		ApiJson.errorWithDefaultMessage(wrongCase, ErrorCode.INVALID_CREDENTIALS);
	}

	@Test
	@DisplayName("AC-D3 비밀번호가 틀리면 401 INVALID_CREDENTIALS")
	void wrongPasswordIsInvalidCredentials() throws Exception {
		String loginId = uniqueLoginId();
		insertMember(loginId, PASSWORD);

		MvcResult result = login(loginId, "Wr0ngPassword", null);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INVALID_CREDENTIALS);
	}

	@Test
	@DisplayName("AC-D4 없는 아이디도 401 INVALID_CREDENTIALS 이고 본문이 비밀번호 오류와 완전히 같다(사용자 열거 방지)")
	void unknownLoginIdHasSameBodyAsWrongPassword() throws Exception {
		String loginId = uniqueLoginId();
		insertMember(loginId, PASSWORD);

		MvcResult wrongPassword = login(loginId, "Wr0ngPassword", null);
		MvcResult unknownId = login(uniqueLoginId(), "Wr0ngPassword", null);

		ApiJson.errorWithDefaultMessage(unknownId, ErrorCode.INVALID_CREDENTIALS);
		assertThat(unknownId.getResponse().getStatus()).isEqualTo(wrongPassword.getResponse().getStatus());
		assertThat(ApiJson.body(unknownId)).isEqualTo(ApiJson.body(wrongPassword));
		assertThat(ApiJson.bodyText(unknownId)).isEqualTo(ApiJson.bodyText(wrongPassword));
	}

	@Test
	@DisplayName("AC-D6 게스트(login_id NULL)로는 로그인할 수 없다 — 아이디 없음과 같은 401")
	void guestCannotLogIn() throws Exception {
		AppUser guest = insertGuest();

		MvcResult byUserIdPrefix = login(guest.getUserId().substring(0, 20), PASSWORD, null);
		MvcResult byLiteralNull = login("null", PASSWORD, null);

		ApiJson.errorWithDefaultMessage(byUserIdPrefix, ErrorCode.INVALID_CREDENTIALS);
		ApiJson.errorWithDefaultMessage(byLiteralNull, ErrorCode.INVALID_CREDENTIALS);
	}

	@Test
	@DisplayName("A3 로그인에는 가입 형식 규칙을 적용하지 않는다: 형식 규칙 위반 loginId 는 400 이 아니라 401")
	void loginDoesNotApplySignupFormatRules() throws Exception {
		MvcResult result = login("ab", "short", null);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INVALID_CREDENTIALS);
	}

	@ParameterizedTest(name = "[{index}] body={0}")
	@ValueSource(strings = {"{}", "{\"password\":\"Passw0rd!\"}", "{\"loginId\":\"alice01\"}",
			"{\"loginId\":null,\"password\":\"Passw0rd!\"}", "{\"loginId\":\"alice01\",\"password\":null}",
			"{\"loginId\":\"\",\"password\":\"Passw0rd!\"}", "{\"loginId\":\"alice01\",\"password\":\"\"}",
			"{\"loginId\":\"   \",\"password\":\"Passw0rd!\"}", "{\"loginId\":\"alice01\",\"password\":\"    \"}"})
	@DisplayName("AC-D7 필드 누락·null·빈 문자열·공백만이면 400 INVALID_REQUEST")
	void rejectsMissingOrBlankFields(String body) throws Exception {
		MvcResult result = loginRaw(body, null);

		ApiJson.error(result, ErrorCode.INVALID_REQUEST);
	}

	@Test
	@DisplayName("AC-D7 loginId 21자·password 65자는 400 INVALID_REQUEST, 20자·64자는 검증을 통과해 401")
	void enforcesLengthCaps() throws Exception {
		MvcResult longLoginId = login("a".repeat(21), PASSWORD, null);
		MvcResult longPassword = login("alice01", "a1" + "x".repeat(63), null);
		MvcResult atLoginIdCap = login("a".repeat(20), PASSWORD, null);
		MvcResult atPasswordCap = login(uniqueLoginId(), "a1" + "x".repeat(62), null);

		ApiJson.error(longLoginId, ErrorCode.INVALID_REQUEST);
		ApiJson.error(longPassword, ErrorCode.INVALID_REQUEST);
		ApiJson.errorWithDefaultMessage(atLoginIdCap, ErrorCode.INVALID_CREDENTIALS);
		ApiJson.errorWithDefaultMessage(atPasswordCap, ErrorCode.INVALID_CREDENTIALS);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-D8 만료·위조 토큰이 헤더에 붙어 있어도 로그인은 정상 처리된다(토큰 무시)")
	void ignoresExpiredOrForgedToken(String description, String token) throws Exception {
		String loginId = uniqueLoginId();
		insertMember(loginId, PASSWORD);

		MvcResult result = login(loginId, PASSWORD, token);

		ApiJson.successData(result, 200);
	}

	@Test
	@DisplayName("AC-D9 유효한 게스트 토큰을 붙여도 게스트 데이터는 합쳐지지 않고 새 토큰의 sub 는 회원의 userId 다")
	void guestTokenIsIgnoredAndNotMerged() throws Exception {
		String loginId = uniqueLoginId();
		AppUser member = insertMember(loginId, PASSWORD);
		AppUser guest = insertGuest();

		JsonNode data = ApiJson.successData(login(loginId, PASSWORD, guestToken(guest.getUserId())), 200);

		assertThat(data.get("userId").stringValue()).isEqualTo(member.getUserId()).isNotEqualTo(guest.getUserId());
		Jwt jwt = JwtTestSupport.decode(data.get("accessToken").stringValue());
		assertThat(jwt.getSubject()).isEqualTo(member.getUserId());
		assertThat(userRow(guest.getUserId()).get("is_guest")).isEqualTo(true);
		assertThat(userRow(guest.getUserId()).get("login_id")).isNull();
	}

	@Test
	@DisplayName("AC-D10 성공·실패 응답 어디에도 password, passwordHash 가 없다")
	void responsesNeverExposeSecrets() throws Exception {
		String loginId = uniqueLoginId();
		AppUser member = insertMember(loginId, PASSWORD);
		String storedHash = (String) userRow(member.getUserId()).get("password_hash");

		MvcResult success = login(loginId, PASSWORD, null);
		MvcResult failure = login(loginId, "Wr0ngPassword", null);

		assertThat(ApiJson.keys(ApiJson.successData(success, 200)))
				.isEqualTo(Set.of("accessToken", "guest", "loginId", "userId"));
		for (MvcResult result : new MvcResult[] {success, failure}) {
			String body = ApiJson.bodyText(result);
			assertThat(body).doesNotContain(PASSWORD).doesNotContain("Wr0ngPassword").doesNotContain("passwordHash")
					.doesNotContain(storedHash);
			assertThat(body.toLowerCase()).doesNotContain("\"password");
		}
	}
}
