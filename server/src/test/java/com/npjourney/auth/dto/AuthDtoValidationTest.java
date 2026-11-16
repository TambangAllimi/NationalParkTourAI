package com.npjourney.auth.dto;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.user.dto.GuestSessionResponseDto;
import com.npjourney.user.entity.AppUser;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.databind.json.JsonMapper;

@DisplayName("인증 DTO: 입력 검증 경계·toString 마스킹·응답 키 집합")
class AuthDtoValidationTest {

	private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();
	private static final String VALID_PASSWORD = "Passw0rd!";
	private static final String VALID_LOGIN_ID = "alice01";
	private static final JsonMapper MAPPER = JsonMapper.builder().build();

	private static Set<String> violatedFields(Object dto) {
		return VALIDATOR.validate(dto).stream()
				.map(violation -> violation.getPropertyPath().toString())
				.collect(Collectors.toSet());
	}

	// ---- 회원가입 loginId (AC-B3)

	@ParameterizedTest(name = "[{index}] loginId=\"{0}\" 은 허용된다")
	@ValueSource(strings = {"abcd", "Alice01", "a_b_", "____", "12345678901234567890"})
	@DisplayName("AC-B3 loginId 영문·숫자·밑줄 4~20자는 통과한다(4자, 20자 경계 포함)")
	void signupLoginIdAccepted(String loginId) {
		assertThat(violatedFields(new AuthSignupRequestDto(loginId, VALID_PASSWORD))).isEmpty();
	}

	@ParameterizedTest(name = "[{index}] loginId=\"{0}\" 은 거부된다")
	@ValueSource(strings = {"abc", "123456789012345678901", "ali ce", "한글아이디", "ab-cd", "ab@cd", "ab.cd", " alice01",
			"alice01 ", "alice01\n", "    "})
	@NullAndEmptySource
	@DisplayName("AC-B3·B5 loginId 3자, 21자, 허용 외 문자, 앞뒤 공백, 빈 값·null 은 거부된다")
	void signupLoginIdRejected(String loginId) {
		assertThat(violatedFields(new AuthSignupRequestDto(loginId, VALID_PASSWORD))).contains("loginId");
	}

	// ---- 회원가입 password (AC-B4)

	@ParameterizedTest(name = "[{index}] password 는 허용된다")
	@ValueSource(strings = {"Passw0rd", "Passw0rd!", "a1234567", "1234567a", "Pass#word123", "p1!@#$%^&*()_+"})
	@DisplayName("AC-B4 영문·숫자를 각 1자 이상 포함한 공백 없는 ASCII 8자 이상은 통과한다(8자 경계)")
	void signupPasswordAccepted(String password) {
		assertThat(violatedFields(new AuthSignupRequestDto(VALID_LOGIN_ID, password))).isEmpty();
	}

	@Test
	@DisplayName("AC-B4 password 64자는 통과하고 65자는 거부된다")
	void signupPasswordLengthUpperBound() {
		String sixtyFour = "a1" + "x".repeat(62);
		String sixtyFive = sixtyFour + "x";

		assertThat(violatedFields(new AuthSignupRequestDto(VALID_LOGIN_ID, sixtyFour))).isEmpty();
		assertThat(violatedFields(new AuthSignupRequestDto(VALID_LOGIN_ID, sixtyFive))).contains("password");
	}

	@ParameterizedTest(name = "[{index}] password=\"{0}\" 은 거부된다")
	@ValueSource(strings = {"Pass0rd", "12345678", "abcdefgh", "Pass w0rd1", "비밀번호1234abcd", "Pass\tw0rd1", "Passw0rd1\n",
			"        "})
	@NullAndEmptySource
	@DisplayName("AC-B4·B5 7자, 숫자만, 영문만, 공백·한글·개행 포함, 빈 값·null 은 거부된다")
	void signupPasswordRejected(String password) {
		assertThat(violatedFields(new AuthSignupRequestDto(VALID_LOGIN_ID, password))).contains("password");
	}

	@ParameterizedTest(name = "[{index}] 잘못된 password 로 가입 검증 메시지를 만들어도 값을 되풀이하지 않는다")
	@ValueSource(strings = {"short1", "onlyletters", "12345678", "has space 1a"})
	@DisplayName("AC-B5 검증 메시지는 입력한 비밀번호 값을 담지 않는다")
	void signupValidationMessagesDoNotEchoPassword(String password) {
		Set<ConstraintViolation<AuthSignupRequestDto>> violations =
				VALIDATOR.validate(new AuthSignupRequestDto(VALID_LOGIN_ID, password));

		assertThat(violations).isNotEmpty();
		assertThat(violations).allSatisfy(violation -> assertThat(violation.getMessage()).doesNotContain(password));
	}

	// ---- 로그인 (AC-D7): 형식 규칙 없이 필수·공백 아님·길이 상한만

	@Test
	@DisplayName("AC-D7 로그인은 가입 형식 규칙을 적용하지 않는다(짧거나 특수문자가 있어도 길이 안이면 통과)")
	void loginHasNoFormatRules() {
		assertThat(violatedFields(new AuthLoginRequestDto("a-b", "short"))).isEmpty();
		assertThat(violatedFields(new AuthLoginRequestDto("한글ID", "비밀번호"))).isEmpty();
	}

	@Test
	@DisplayName("AC-D7 loginId 20자는 통과하고 21자는 거부된다")
	void loginIdUpperBound() {
		assertThat(violatedFields(new AuthLoginRequestDto("a".repeat(20), VALID_PASSWORD))).isEmpty();
		assertThat(violatedFields(new AuthLoginRequestDto("a".repeat(21), VALID_PASSWORD))).contains("loginId");
	}

	@Test
	@DisplayName("AC-D7 password 64자는 통과하고 65자는 거부된다")
	void loginPasswordUpperBound() {
		assertThat(violatedFields(new AuthLoginRequestDto(VALID_LOGIN_ID, "a".repeat(64)))).isEmpty();
		assertThat(violatedFields(new AuthLoginRequestDto(VALID_LOGIN_ID, "a".repeat(65)))).contains("password");
	}

	@ParameterizedTest(name = "[{index}] 필드=\"{0}\" 은 거부된다")
	@ValueSource(strings = {"   ", "\t"})
	@NullAndEmptySource
	@DisplayName("AC-D7 loginId·password 가 null·빈 문자열·공백이면 거부된다")
	void loginBlankFieldsRejected(String blank) {
		assertThat(violatedFields(new AuthLoginRequestDto(blank, VALID_PASSWORD))).contains("loginId");
		assertThat(violatedFields(new AuthLoginRequestDto(VALID_LOGIN_ID, blank))).contains("password");
	}

	// ---- toString 마스킹 (AC-B9)

	@Test
	@DisplayName("AC-B9 가입 요청 DTO 의 toString 에 비밀번호가 없다")
	void signupToStringMasksPassword() {
		String text = new AuthSignupRequestDto(VALID_LOGIN_ID, VALID_PASSWORD).toString();

		assertThat(text).doesNotContain(VALID_PASSWORD);
	}

	@Test
	@DisplayName("AC-B9 로그인 요청 DTO 의 toString 에 비밀번호가 없다")
	void loginToStringMasksPassword() {
		String text = new AuthLoginRequestDto(VALID_LOGIN_ID, VALID_PASSWORD).toString();

		assertThat(text).doesNotContain(VALID_PASSWORD);
	}

	// ---- 응답 키 집합 (계약 docs/contracts/auth.*.json)

	@Test
	@DisplayName("AC-A1 GuestSessionResponseDto 의 키는 계약(auth.guest.json)과 같다")
	void guestResponseKeysMatchContract() {
		var node = MAPPER.valueToTree(GuestSessionResponseDto.of(AppUser.createGuest("u1"), "token"));

		assertThat(ApiJson.keys(node)).isEqualTo(ApiJson.contractKeys("auth.guest.json", "/responses/201/data"));
		assertThat(ApiJson.keys(node)).containsExactly("accessToken", "guest", "userId");
	}

	@Test
	@DisplayName("AC-B8·D10 AuthResponseDto 의 키는 계약(auth.signup.json, auth.login.json)과 같고 password 류 키가 없다")
	void authResponseKeysMatchContract() {
		var node = MAPPER.valueToTree(AuthResponseDto.of(AppUser.createMember("u1", "alice01", "$2a$10$hash"), "token"));

		assertThat(ApiJson.keys(node)).isEqualTo(ApiJson.contractKeys("auth.signup.json", "/responses/201/data"));
		assertThat(ApiJson.keys(node)).isEqualTo(ApiJson.contractKeys("auth.login.json", "/responses/200/data"));
		assertThat(ApiJson.keys(node)).noneMatch(key -> key.toLowerCase().contains("password"));
		assertThat(node.toString()).doesNotContain("$2a$");
	}

	@Test
	@DisplayName("AC-E3 AuthMeResponseDto 의 키는 정확히 userId, guest, loginId 이고 계약(auth.me.json)과 같다")
	void meResponseKeysMatchContract() {
		var member = MAPPER.valueToTree(AuthMeResponseDto.from(AppUser.createMember("u1", "alice01", "$2a$10$hash")));
		var guest = MAPPER.valueToTree(AuthMeResponseDto.from(AppUser.createGuest("u2")));

		assertThat(ApiJson.keys(member)).containsExactly("guest", "loginId", "userId");
		assertThat(ApiJson.keys(member)).isEqualTo(ApiJson.contractKeys("auth.me.json", "/responses/200/member/data"));
		assertThat(ApiJson.keys(guest)).isEqualTo(ApiJson.contractKeys("auth.me.json", "/responses/200/guest/data"));
		assertThat(guest.get("loginId").isNull()).as("게스트 loginId 키는 존재하고 값은 null").isTrue();
	}
}
