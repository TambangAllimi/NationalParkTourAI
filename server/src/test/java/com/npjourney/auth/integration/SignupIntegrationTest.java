package com.npjourney.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.exception.ErrorCode;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

@ExtendWith(OutputCaptureExtension.class)
@DisplayName("AUTH-01 회원가입·신규 (통합: 실제 Security·PostgreSQL)")
class SignupIntegrationTest extends AuthIntegrationTestSupport {

	private static final String BCRYPT_FORMAT = "^\\$2[aby]\\$10\\$.+";

	/** 같은 실행에서 겹치지 않는 소문자 hex 문자열(길이 지정). */
	private static String hex(int length) {
		return UUID.randomUUID().toString().replace("-", "").substring(0, length);
	}

	private static String loginIdOfLength(int length) {
		return "u" + hex(length - 1);
	}

	private static String passwordOfLength(int length) {
		return "a1" + "x".repeat(length - 2);
	}

	// ---- AC-B1, B2, B10

	@Test
	@DisplayName("AC-B1 토큰 없이 유효한 값으로 가입하면 201, 새 UUID userId, guest=false, 토큰 guest=false·sub=userId, DB 에 BCrypt 해시가 저장된다")
	void signsUpNewMember() throws Exception {
		String loginId = uniqueLoginId();

		JsonNode data = ApiJson.successData(signup(loginId, PASSWORD, null), 201);

		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.contractKeys("auth.signup.json", "/responses/201/data"));
		assertThat(data.get("guest").booleanValue()).isFalse();
		assertThat(data.get("loginId").stringValue()).isEqualTo(loginId);
		String userId = data.get("userId").stringValue();
		assertThat(UUID.fromString(userId)).hasToString(userId);
		Jwt jwt = JwtTestSupport.decode(data.get("accessToken").stringValue());
		assertThat(jwt.getSubject()).isEqualTo(userId);
		assertThat(jwt.getClaimAsBoolean("guest")).isFalse();
		assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt()))
				.isEqualTo(Duration.ofMinutes(JwtTestSupport.TTL_MINUTES));
		Map<String, Object> row = userRow(userId);
		assertThat(row).isNotNull();
		assertThat(row.get("is_guest")).isEqualTo(false);
		assertThat(row.get("login_id")).isEqualTo(loginId);
		assertThat((String) row.get("password_hash")).matches(BCRYPT_FORMAT).isNotEqualTo(PASSWORD);
	}

	@Test
	@DisplayName("AC-B2 대문자가 섞인 loginId 로 가입하면 DB 와 응답의 loginId 는 소문자다")
	void normalizesLoginIdToLowerCase() throws Exception {
		String lower = uniqueLoginId();
		String mixed = lower.toUpperCase();

		JsonNode data = ApiJson.successData(signup(mixed, PASSWORD, null), 201);

		assertThat(data.get("loginId").stringValue()).isEqualTo(lower);
		assertThat(userRow(data.get("userId").stringValue()).get("login_id")).isEqualTo(lower);
	}

	@Test
	@DisplayName("AC-B10 같은 비밀번호로 가입한 두 계정의 password_hash 는 서로 다르다(솔트)")
	void sameSecretYieldsDifferentHashes() throws Exception {
		JsonNode first = ApiJson.successData(signup(uniqueLoginId(), PASSWORD, null), 201);
		JsonNode second = ApiJson.successData(signup(uniqueLoginId(), PASSWORD, null), 201);

		Object firstHash = userRow(first.get("userId").stringValue()).get("password_hash");
		Object secondHash = userRow(second.get("userId").stringValue()).get("password_hash");
		assertThat(firstHash).isNotNull().isNotEqualTo(secondHash);
	}

	// ---- AC-B3, B4 경계

	@ParameterizedTest(name = "[{index}] loginId {0}자는 가입된다")
	@ValueSource(ints = {4, 20})
	@DisplayName("AC-B3 loginId 4자·20자(경계)는 201")
	void acceptsLoginIdBoundaries(int length) throws Exception {
		String loginId = loginIdOfLength(length);

		JsonNode data = ApiJson.successData(signup(loginId, PASSWORD, null), 201);

		assertThat(data.get("loginId").stringValue()).isEqualTo(loginId);
	}

	@ParameterizedTest(name = "[{index}] loginId \"{0}\" 은 400")
	@ValueSource(strings = {"abc", "abcdefghij1234567890x", "ali ce01", "앨리스앨리스", "ali-ce01", "ali@ce01", "ali.ce01",
			" alice01", "alice01 ", "alice01\n"})
	@DisplayName("AC-B3 loginId 3자·21자, 허용 외 문자, 앞뒤 공백은 400 INVALID_REQUEST 이고 행을 만들지 않는다")
	void rejectsInvalidLoginId(String loginId) throws Exception {
		int before = countUsers();

		MvcResult result = signup(loginId, PASSWORD, null);

		ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertThat(countUsers()).isEqualTo(before);
	}

	@ParameterizedTest(name = "[{index}] password {0}자는 가입된다")
	@ValueSource(ints = {8, 64})
	@DisplayName("AC-B4 password 8자·64자(경계, 영문+숫자)는 201")
	void acceptsPasswordBoundaries(int length) throws Exception {
		MvcResult result = signup(uniqueLoginId(), passwordOfLength(length), null);

		ApiJson.successData(result, 201);
	}

	@ParameterizedTest(name = "[{index}] password \"{0}\" 은 400")
	@ValueSource(strings = {"a1xxxxx", "12345678", "abcdefgh", "Pass w0rd!", "패스워드1234abcd", "Passw0rd!\t"})
	@DisplayName("AC-B4 password 7자, 숫자만, 영문만, 공백·한글 포함은 400 INVALID_REQUEST")
	void rejectsInvalidPassword(String password) throws Exception {
		MvcResult result = signup(uniqueLoginId(), password, null);

		ApiJson.error(result, ErrorCode.INVALID_REQUEST);
	}

	@Test
	@DisplayName("AC-B4 password 65자는 400 INVALID_REQUEST")
	void rejectsPasswordOver64() throws Exception {
		MvcResult result = signup(uniqueLoginId(), passwordOfLength(65), null);

		ApiJson.error(result, ErrorCode.INVALID_REQUEST);
	}

	// ---- AC-B5

	@ParameterizedTest(name = "[{index}] body={0}")
	@ValueSource(strings = {"{}", "{\"password\":\"Passw0rd!\"}", "{\"loginId\":\"alice01\"}",
			"{\"loginId\":null,\"password\":\"Passw0rd!\"}", "{\"loginId\":\"alice01\",\"password\":null}",
			"{\"loginId\":\"\",\"password\":\"Passw0rd!\"}", "{\"loginId\":\"alice01\",\"password\":\"\"}",
			"{\"loginId\":\"    \",\"password\":\"Passw0rd!\"}", "{\"loginId\":\"alice01\",\"password\":\"        \"}"})
	@DisplayName("AC-B5 필드 누락·null·빈 문자열·공백만이면 400 INVALID_REQUEST")
	void rejectsMissingOrBlankFields(String body) throws Exception {
		MvcResult result = signupRaw(body, null);

		ApiJson.error(result, ErrorCode.INVALID_REQUEST);
	}

	@ParameterizedTest(name = "[{index}] body=\"{0}\"")
	@NullAndEmptySource
	@ValueSource(strings = {"{\"loginId\":\"alice01\",", "not json", "[]"})
	@DisplayName("AC-B5 body 없음·깨진 JSON 은 400 INVALID_REQUEST")
	void rejectsMissingOrBrokenBody(String body) throws Exception {
		MvcResult result = mockMvc.perform(post(SIGNUP_URL).contentType(MediaType.APPLICATION_JSON)
				.content(body == null ? new byte[0] : body.getBytes(StandardCharsets.UTF_8))).andReturn();

		ApiJson.error(result, ErrorCode.INVALID_REQUEST);
	}

	@Test
	@DisplayName("AC-B5 Content-Type 이 JSON 이 아니면 415 UNSUPPORTED_MEDIA_TYPE")
	void rejectsNonJsonContentType() throws Exception {
		MvcResult result = mockMvc.perform(post(SIGNUP_URL).contentType(MediaType.TEXT_PLAIN)
				.content(json(uniqueLoginId(), PASSWORD))).andReturn();

		ApiJson.error(result, ErrorCode.UNSUPPORTED_MEDIA_TYPE);
	}

	@Test
	@DisplayName("AC-B5 400 메시지에 사용자가 입력한 비밀번호 값이 들어 있지 않다")
	void validationMessageDoesNotEchoPassword() throws Exception {
		// 7자(영문+숫자): AC-B4 의 8자 미만이라 반드시 400, 접두사 q7 + hex 로 메시지에 우연히 포함될 수 없다.
		String rejectedPassword = "q7" + hex(5);

		MvcResult result = signup(uniqueLoginId(), rejectedPassword, null);

		JsonNode error = ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertThat(error.get("message").stringValue()).doesNotContain(rejectedPassword);
		assertThat(ApiJson.bodyText(result)).doesNotContain(rejectedPassword);
	}

	// ---- AC-B6

	@Test
	@DisplayName("AC-B6 같은 loginId 로 두 번째 가입하면 409 DUPLICATE_LOGIN_ID, 행이 늘지 않고 기존 계정은 그대로다")
	void rejectsDuplicateLoginId() throws Exception {
		String loginId = uniqueLoginId();
		JsonNode first = ApiJson.successData(signup(loginId, PASSWORD, null), 201);
		int before = countUsers();

		MvcResult second = signup(loginId, "An0therPass", null);

		ApiJson.errorWithDefaultMessage(second, ErrorCode.DUPLICATE_LOGIN_ID);
		assertThat(countUsers()).isEqualTo(before);
		assertThat(countByLoginId(loginId)).isEqualTo(1);
		assertThat(userRow(first.get("userId").stringValue()).get("login_id")).isEqualTo(loginId);
	}

	@Test
	@DisplayName("AC-B6 대소문자만 다른 loginId 도 409 DUPLICATE_LOGIN_ID")
	void rejectsDuplicateLoginIdIgnoringCase() throws Exception {
		String lower = uniqueLoginId();
		ApiJson.successData(signup(lower, PASSWORD, null), 201);
		int before = countUsers();

		MvcResult second = signup(lower.toUpperCase(), PASSWORD, null);

		ApiJson.errorWithDefaultMessage(second, ErrorCode.DUPLICATE_LOGIN_ID);
		assertThat(countUsers()).isEqualTo(before);
	}

	// ---- AC-B8, B9 보안

	@Test
	@DisplayName("AC-B8 성공·400·409 모든 응답에 평문 비밀번호, passwordHash, $2a$ 가 없고 password* 키도 없다")
	void responsesNeverExposeSecrets() throws Exception {
		String loginId = uniqueLoginId();
		String password = "Zq9" + hex(10);
		MvcResult created = signup(loginId, password, null);
		MvcResult duplicate = signup(loginId, password, null);
		MvcResult invalid = signup(uniqueLoginId(), "tooshort", null);

		assertThat(created.getResponse().getStatus()).isEqualTo(201);
		assertThat(duplicate.getResponse().getStatus()).isEqualTo(409);
		assertThat(invalid.getResponse().getStatus()).isEqualTo(400);
		for (MvcResult result : new MvcResult[] {created, duplicate, invalid}) {
			String body = ApiJson.bodyText(result);
			assertThat(body).doesNotContain(password).doesNotContain("passwordHash").doesNotContain("$2a$")
					.doesNotContain("$2b$").doesNotContain("$2y$");
			assertThat(passwordKeysIn(ApiJson.parse(body))).as("password* 키: %s", body).isEmpty();
		}
	}

	/** JSON 전체(재귀)에서 password 로 시작하는 객체 키를 모은다. 문자열 값은 검사하지 않는다. */
	private static List<String> passwordKeysIn(JsonNode node) {
		List<String> found = new ArrayList<>();
		if (node.isObject()) {
			for (String key : node.propertyNames()) {
				if (key.toLowerCase().startsWith("password")) {
					found.add(key);
				}
				found.addAll(passwordKeysIn(node.get(key)));
			}
		}
		else if (node.isArray()) {
			node.forEach(element -> found.addAll(passwordKeysIn(element)));
		}
		return found;
	}

	@Test
	@DisplayName("AC-B9 가입·로그인 성공/실패 흐름의 콘솔 출력에 평문 비밀번호, 해시, 토큰 값이 없다")
	void outputNeverContainsSecrets(CapturedOutput output) throws Exception {
		String loginId = uniqueLoginId();
		String password = "Zq9" + hex(10);
		String wrongPassword = "Wr0ng" + hex(10);

		JsonNode signedUp = ApiJson.successData(signup(loginId, password, null), 201);
		JsonNode loggedIn = ApiJson.successData(login(loginId, password, null), 200);
		login(loginId, wrongPassword, null);
		login(uniqueLoginId(), wrongPassword, null);
		signup(loginId, password, null);
		signup(uniqueLoginId(), wrongPassword.substring(0, 5), null);

		String hash = (String) userRow(signedUp.get("userId").stringValue()).get("password_hash");
		assertThat(output.getAll()).doesNotContain(password).doesNotContain(wrongPassword).doesNotContain(hash)
				.doesNotContain(signedUp.get("accessToken").stringValue())
				.doesNotContain(loggedIn.get("accessToken").stringValue());
	}

	@Test
	@DisplayName("AC-B1 응답 data 의 키 집합은 userId·guest·loginId·accessToken 이다")
	void responseKeySet() throws Exception {
		JsonNode data = ApiJson.successData(signup(uniqueLoginId(), PASSWORD, null), 201);

		assertThat(ApiJson.keys(data)).isEqualTo(Set.of("accessToken", "guest", "loginId", "userId"));
	}
}
