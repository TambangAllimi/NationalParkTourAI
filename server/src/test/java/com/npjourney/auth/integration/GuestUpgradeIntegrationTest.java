package com.npjourney.auth.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.user.entity.AppUser;
import java.time.LocalDate;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

@DisplayName("AUTH-01 게스트 승격 (통합: 실제 Security·PostgreSQL)")
class GuestUpgradeIntegrationTest extends AuthIntegrationTestSupport {

	private static final String ALREADY_MEMBER_MESSAGE = "이미 회원으로 로그인된 상태입니다.";

	@Autowired
	JourneyRepository journeyRepository;

	private void assertStillPlainGuest(String userId) {
		Map<String, Object> row = userRow(userId);
		assertThat(row).isNotNull();
		assertThat(row.get("is_guest")).isEqualTo(true);
		assertThat(row.get("login_id")).isNull();
		assertThat(row.get("password_hash")).isNull();
	}

	@Test
	@DisplayName("AC-C1 USR-01 로 받은 게스트 토큰으로 가입하면 같은 userId 가 회원이 되고 app_user 행 수는 그대로다")
	void upgradesGuestKeepingUserId() throws Exception {
		JsonNode guest = ApiJson.successData(postGuest(null), 201);
		String userId = guest.get("userId").stringValue();
		String loginId = uniqueLoginId();
		int before = countUsers();

		JsonNode data = ApiJson.successData(signup(loginId, PASSWORD, guest.get("accessToken").stringValue()), 201);

		assertThat(data.get("userId").stringValue()).isEqualTo(userId);
		assertThat(data.get("guest").booleanValue()).isFalse();
		assertThat(data.get("loginId").stringValue()).isEqualTo(loginId);
		assertThat(countUsers()).isEqualTo(before);
		Map<String, Object> row = userRow(userId);
		assertThat(row.get("is_guest")).isEqualTo(false);
		assertThat(row.get("login_id")).isEqualTo(loginId);
		assertThat((String) row.get("password_hash")).matches("^\\$2[aby]\\$10\\$.+");
	}

	@Test
	@DisplayName("AC-C2 승격 후에도 게스트 시절의 Journey 가 그대로이고, 새 토큰으로 소유권 검사·/auth/me 가 통과한다")
	void keepsExistingJourneyAfterUpgrade() throws Exception {
		AppUser guest = insertGuest();
		String userId = guest.getUserId();
		Journey journey = journeyRepository.save(Journey.create(guest, null, ParkName.NAEJANGSAN, "t",
				DurationType.DAY_TRIP, TransportType.PRIVATE_CAR, LocalDate.now()));
		UUID journeyId = journey.getJourneyId();

		JsonNode data = ApiJson.successData(signup(uniqueLoginId(), PASSWORD, guestToken(userId)), 201);

		String newToken = data.get("accessToken").stringValue();
		List<Journey> journeys = journeyRepository.findByUser_UserIdOrderByUpdatedAtDesc(userId);
		assertThat(journeys).extracting(Journey::getJourneyId).containsExactly(journeyId);
		ApiJson.successData(getWith("/api/v1/test/owned/" + userId, JwtTestSupport.bearer(newToken)), 200);
		JsonNode me = ApiJson.successData(me(newToken), 200);
		assertThat(me.get("userId").stringValue()).isEqualTo(userId);
		assertThat(me.get("guest").booleanValue()).isFalse();
	}

	@Test
	@DisplayName("AC-C3 승격 응답의 새 토큰은 guest=false·sub 동일, 승격 전 게스트 토큰도 유효하지만 /auth/me 는 DB 기준 guest=false 다")
	void oldGuestTokenStaysValidAndMeReflectsDatabase() throws Exception {
		AppUser guest = insertGuest();
		String oldToken = guestToken(guest.getUserId());

		JsonNode data = ApiJson.successData(signup(uniqueLoginId(), PASSWORD, oldToken), 201);

		Jwt newJwt = JwtTestSupport.decode(data.get("accessToken").stringValue());
		assertThat(newJwt.getSubject()).isEqualTo(guest.getUserId());
		assertThat(newJwt.getClaimAsBoolean("guest")).isFalse();
		ApiJson.successData(getWith(PROTECTED_PROBE_URL, JwtTestSupport.bearer(oldToken)), 200);
		JsonNode me = ApiJson.successData(me(oldToken), 200);
		assertThat(me.get("guest").booleanValue()).isFalse();
	}

	@Test
	@DisplayName("AC-C4 이미 있는 loginId 로 승격하면 409 이고 게스트는 그대로, 같은 토큰으로 다른 loginId 재시도는 201")
	void duplicateDuringUpgradeKeepsGuestIntact() throws Exception {
		String takenLoginId = uniqueLoginId();
		insertMember(takenLoginId, PASSWORD);
		AppUser guest = insertGuest();
		String token = guestToken(guest.getUserId());

		MvcResult conflict = signup(takenLoginId, PASSWORD, token);

		ApiJson.errorWithDefaultMessage(conflict, ErrorCode.DUPLICATE_LOGIN_ID);
		assertStillPlainGuest(guest.getUserId());
		String retryLoginId = uniqueLoginId();
		JsonNode retried = ApiJson.successData(signup(retryLoginId, PASSWORD, token), 201);
		assertThat(retried.get("userId").stringValue()).isEqualTo(guest.getUserId());
		assertThat(retried.get("loginId").stringValue()).isEqualTo(retryLoginId);
	}

	@Test
	@DisplayName("AC-C5 회원 토큰으로 signup 하면 403 FORBIDDEN(고정 메시지), DB 불변, 새 계정 미생성")
	void memberTokenCannotSignUpAgain() throws Exception {
		String memberLoginId = uniqueLoginId();
		AppUser member = insertMember(memberLoginId, PASSWORD);
		String newLoginId = uniqueLoginId();
		String hashBefore = (String) userRow(member.getUserId()).get("password_hash");
		int before = countUsers();

		MvcResult result = signup(newLoginId, "An0therPass", memberToken(member.getUserId()));

		JsonNode error = ApiJson.error(result, ErrorCode.FORBIDDEN);
		assertThat(error.get("message").stringValue()).isEqualTo(ALREADY_MEMBER_MESSAGE);
		assertThat(countUsers()).isEqualTo(before);
		assertThat(countByLoginId(newLoginId)).isZero();
		Map<String, Object> row = userRow(member.getUserId());
		assertThat(row.get("login_id")).isEqualTo(memberLoginId);
		assertThat(row.get("password_hash")).isEqualTo(hashBefore);
	}

	@Test
	@DisplayName("AC-C5 승격 후 이전 게스트 토큰(guest claim=true)으로 다시 signup 해도 DB 상태 기준으로 403 FORBIDDEN")
	void staleGuestTokenAfterUpgradeIsForbidden() throws Exception {
		AppUser guest = insertGuest();
		String oldToken = guestToken(guest.getUserId());
		String loginId = uniqueLoginId();
		ApiJson.successData(signup(loginId, PASSWORD, oldToken), 201);
		String secondLoginId = uniqueLoginId();

		MvcResult result = signup(secondLoginId, PASSWORD, oldToken);

		JsonNode error = ApiJson.error(result, ErrorCode.FORBIDDEN);
		assertThat(error.get("message").stringValue()).isEqualTo(ALREADY_MEMBER_MESSAGE);
		assertThat(countByLoginId(secondLoginId)).isZero();
		assertThat(userRow(guest.getUserId()).get("login_id")).isEqualTo(loginId);
	}

	@Test
	@DisplayName("AC-C6 서명은 유효하지만 DB 에 없는 sub 로 signup 하면 404 USER_NOT_FOUND, 새 계정 미생성")
	void unknownSubjectIsNotFound() throws Exception {
		String ghostUserId = UUID.randomUUID().toString();
		String loginId = uniqueLoginId();
		int before = countUsers();

		MvcResult result = signup(loginId, PASSWORD, guestToken(ghostUserId));

		ApiJson.errorWithDefaultMessage(result, ErrorCode.USER_NOT_FOUND);
		assertThat(countUsers()).isEqualTo(before);
		assertThat(countByLoginId(loginId)).isZero();
		assertThat(userRow(ghostUserId)).isNull();
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-C7 만료·위조 토큰으로 signup 하면 401 UNAUTHORIZED 이고 새 회원이 생기지 않는다")
	void expiredOrForgedTokenIsUnauthorizedNotSilentSignup(String description, String token) throws Exception {
		String loginId = uniqueLoginId();
		int before = countUsers();

		MvcResult result = signup(loginId, PASSWORD, token);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		assertThat(countUsers()).isEqualTo(before);
		assertThat(countByLoginId(loginId)).isZero();
	}

	@Test
	@DisplayName("AC-C8 유효한 토큰이 있어도 body 검증에 실패하면 400 이고 승격하지 않는다")
	void invalidBodyDoesNotUpgrade() throws Exception {
		AppUser guest = insertGuest();

		MvcResult result = signup("ab", PASSWORD, guestToken(guest.getUserId()));

		ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertStillPlainGuest(guest.getUserId());
	}
}
