package com.npjourney.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.user.entity.AppUser;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

@DisplayName("AUTH-03 내 정보 (통합: 실제 Security·PostgreSQL)")
class MeEndpointIntegrationTest extends AuthIntegrationTestSupport {

	@Test
	@DisplayName("AC-E1 회원 토큰이면 200 {userId, guest:false, loginId}")
	void returnsMember() throws Exception {
		String loginId = uniqueLoginId();
		AppUser member = insertMember(loginId, PASSWORD);

		JsonNode data = ApiJson.successData(me(memberToken(member.getUserId())), 200);

		assertThat(data.get("userId").stringValue()).isEqualTo(member.getUserId());
		assertThat(data.get("guest").booleanValue()).isFalse();
		assertThat(data.get("loginId").stringValue()).isEqualTo(loginId);
	}

	@Test
	@DisplayName("AC-E2 게스트 토큰도 허용: 200 {userId, guest:true, loginId:null} 이며 loginId 키는 존재한다")
	void returnsGuestWithNullLoginId() throws Exception {
		AppUser guest = insertGuest();

		JsonNode data = ApiJson.successData(me(guestToken(guest.getUserId())), 200);

		assertThat(data.get("userId").stringValue()).isEqualTo(guest.getUserId());
		assertThat(data.get("guest").booleanValue()).isTrue();
		assertThat(data.has("loginId")).isTrue();
		assertThat(data.get("loginId").isNull()).isTrue();
	}

	@Test
	@DisplayName("AC-E1·E2 USR-01 이 발급한 토큰과 가입 API 가 발급한 토큰으로 각각 /auth/me 를 호출할 수 있다(발급↔검증 연결)")
	void tokensIssuedByServerAreAcceptedByServer() throws Exception {
		JsonNode guest = ApiJson.successData(postGuest(null), 201);
		String loginId = uniqueLoginId();
		JsonNode member = ApiJson.successData(signup(loginId, PASSWORD, null), 201);

		JsonNode guestMe = ApiJson.successData(me(guest.get("accessToken").stringValue()), 200);
		JsonNode memberMe = ApiJson.successData(me(member.get("accessToken").stringValue()), 200);

		assertThat(guestMe.get("userId").stringValue()).isEqualTo(guest.get("userId").stringValue());
		assertThat(guestMe.get("guest").booleanValue()).isTrue();
		assertThat(memberMe.get("userId").stringValue()).isEqualTo(member.get("userId").stringValue());
		assertThat(memberMe.get("loginId").stringValue()).isEqualTo(loginId);
	}

	@Test
	@DisplayName("AC-E3 응답 키 집합은 정확히 userId·guest·loginId 이며 계약과 같다(password, passwordHash 없음)")
	void responseKeySetIsExact() throws Exception {
		AppUser member = insertMember(uniqueLoginId(), PASSWORD);

		MvcResult result = me(memberToken(member.getUserId()));

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.contractKeys("auth.me.json", "/responses/200/member/data"));
		assertThat(ApiJson.bodyText(result)).doesNotContain("password");
	}

	@Test
	@DisplayName("AC-E4 토큰이 없으면 401 UNAUTHORIZED")
	void withoutTokenIsUnauthorized() throws Exception {
		MvcResult result = me(null);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-E5 만료·위조 토큰은 401 UNAUTHORIZED")
	void expiredOrForgedTokenIsUnauthorized(String description, String token) throws Exception {
		MvcResult result = me(token);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
	}

	@Test
	@DisplayName("AC-E6 서명은 유효하지만 DB 에 없는 sub 면 404 USER_NOT_FOUND")
	void unknownSubjectIsNotFound() throws Exception {
		MvcResult result = me(guestToken(UUID.randomUUID().toString()));

		ApiJson.errorWithDefaultMessage(result, ErrorCode.USER_NOT_FOUND);
	}
}
