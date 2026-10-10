package com.npjourney.user.integration;

import static com.npjourney.session.support.ConditionFixtures.PROFILE_GET_CONTRACT;
import static com.npjourney.session.support.ConditionFixtures.PROFILE_PUT_CONTRACT;
import static com.npjourney.session.support.SessionFixtures.contractNode;
import static com.npjourney.session.support.SessionFixtures.without;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.session.integration.ConditionIntegrationTestSupport;
import com.npjourney.session.support.ContractAssertions;
import org.assertj.core.data.Offset;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

@DisplayName("USR-02·USR-03 프로필 조회·upsert (통합: 실제 Security·PostgreSQL·Flyway)")
class UserProfileIntegrationTest extends ConditionIntegrationTestSupport {

	private static final Set<String> PROFILE_KEYS = Set.of("userId", "staminaLevel", "travelStyle", "foodPref",
			"mobilityPref", "interests", "updatedAt");
	private static final String FULL_BODY = "{\"staminaLevel\":\"LIGHT\",\"travelStyle\":\"힐링,사진\",\"foodPref\":\"한식\","
			+ "\"mobilityPref\":\"PRIVATE_CAR\",\"interests\":\"역사,문화,사진\"}";

	private static Instant instantOf(JsonNode data) {
		return OffsetDateTime.parse(data.get("updatedAt").stringValue()).toInstant();
	}

	/** userId·updatedAt 을 뺀 5필드가 계약 값과 같고, userId 는 path 값, updatedAt 은 OffsetDateTime 으로 파싱된다. */
	private static void assertMatchesProfileContract(JsonNode data, JsonNode contract, String userId) {
		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.keys(contract));
		assertThat(without(data, "userId", "updatedAt")).isEqualTo(without(contract, "userId", "updatedAt"));
		assertThat(data.get("userId").stringValue()).isEqualTo(userId);
		assertThat(instantOf(data)).isNotNull();
	}

	// ---- I. USR-02

	@Test
	@DisplayName("AC-I1·I9·L2·L3 프로필이 있는 본인 조회: 200, 7키, DB 한글 값이 LIGHT·PRIVATE_CAR 로 나오고 계약 값과 같다")
	void readsOwnProfile() throws Exception {
		Caller guest = newGuest();
		insertProfile(guest.userId(), "가볍게", "힐링,사진", "한식", "자차", "역사,문화,사진");

		MvcResult result = getProfile(guest.token(), guest.userId());

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(ApiJson.keys(data)).isEqualTo(new TreeSet<>(PROFILE_KEYS));
		assertMatchesProfileContract(data, contractNode(PROFILE_GET_CONTRACT, "/responses/200/data"), guest.userId());
		assertThat(data.get("staminaLevel").stringValue()).isEqualTo("LIGHT");
		assertThat(data.get("mobilityPref").stringValue()).isEqualTo("PRIVATE_CAR");
	}

	@Test
	@DisplayName("AC-I2·L2 프로필 행이 없는 새 게스트: 200(404 아님), 7키가 모두 null 이고 호출 후에도 user_profile 행은 0 이다")
	void noProfileReturnsAllNullWithoutCreatingRow() throws Exception {
		Caller guest = newGuest();

		JsonNode data = ApiJson.successData(getProfile(guest.token(), guest.userId()), 200);

		assertThat(data).isEqualTo(contractNode(PROFILE_GET_CONTRACT, "/responses/200NoProfile/data"));
		assertThat(ApiJson.keys(data)).hasSize(7);
		assertThat(data.get("userId").isNull()).isTrue();
		assertThat(countProfiles(guest.userId())).isZero();
	}

	@Test
	@DisplayName("AC-I3·L4 남의 userId 는 403 FORBIDDEN(계약 기본 문구, data=null)이고 A 의 프로필 값이 본문에 없다. A 의 토큰으로는 200")
	void otherUsersProfileIsForbidden() throws Exception {
		Caller owner = newGuest();
		Caller intruder = newGuest();
		insertProfile(owner.userId(), "적극적", "비밀여행스타일", "비밀음식", "대중교통", "비밀관심사");

		MvcResult forbidden = getProfile(intruder.token(), owner.userId());

		ContractAssertions.assertContractError(forbidden, ErrorCode.FORBIDDEN, PROFILE_GET_CONTRACT, "/responses/403");
		ContractAssertions.assertNoLeak(forbidden, "비밀여행스타일", "비밀음식", "비밀관심사", owner.userId(), owner.token());
		JsonNode ownerData = ApiJson.successData(getProfile(owner.token(), owner.userId()), 200);
		assertThat(ownerData.get("staminaLevel").stringValue()).isEqualTo("ACTIVE");
	}

	@Test
	@DisplayName("AC-I4·L4 존재하지 않는 userId 는 403 이 아니라 404 USER_NOT_FOUND(계약 기본 문구)")
	void unknownUserIsNotFound() throws Exception {
		Caller guest = newGuest();

		MvcResult result = getProfile(guest.token(), UUID.randomUUID().toString());

		ContractAssertions.assertContractError(result, ErrorCode.USER_NOT_FOUND, PROFILE_GET_CONTRACT,
				"/responses/404");
	}

	@Test
	@DisplayName("AC-I7 토큰은 유효하지만 app_user 행이 삭제된 본인 userId 는 404 USER_NOT_FOUND")
	void deletedSelfIsNotFound() throws Exception {
		Caller guest = newGuest();
		jdbc.update("delete from app_user where user_id = ?", guest.userId());

		MvcResult result = getProfile(guest.token(), guest.userId());

		ApiJson.errorWithDefaultMessage(result, ErrorCode.USER_NOT_FOUND);
	}

	@Test
	@DisplayName("AC-I6·L4 토큰이 없으면 401 UNAUTHORIZED(계약 기본 문구, WWW-Authenticate: Bearer)")
	void getWithoutTokenIsUnauthorized() throws Exception {
		Caller guest = newGuest();

		MvcResult result = getProfile(null, guest.userId());

		ContractAssertions.assertContractError(result, ErrorCode.UNAUTHORIZED, PROFILE_GET_CONTRACT, "/responses/401");
		assertThat(result.getResponse().getHeader(HttpHeaders.WWW_AUTHENTICATE)).startsWith("Bearer");
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-I6 만료·위조 토큰은 401")
	void getWithBadTokensIsUnauthorized(String description, String token) throws Exception {
		Caller guest = newGuest();

		ApiJson.errorWithDefaultMessage(getProfile(token, guest.userId()), ErrorCode.UNAUTHORIZED);
	}

	@Test
	@DisplayName("AC-I6 X-User-Id 헤더만으로는 401 (사칭 방지)")
	void getWithUserIdHeaderOnlyIsUnauthorized() throws Exception {
		Caller guest = newGuest();

		MvcResult result = mockMvc.perform(get(USERS_URL + "/" + guest.userId() + "/profile")
				.header("X-User-Id", guest.userId())).andReturn();

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
	}

	@Test
	@DisplayName("AC-I8 staminaLevel 만 값이 있는 프로필: 그 키만 값이고 나머지 값 키 4개는 null 키로 존재한다")
	void partialProfileHasNullKeys() throws Exception {
		Caller guest = newGuest();
		insertProfile(guest.userId(), "보통", null, null, null, null);

		JsonNode data = ApiJson.successData(getProfile(guest.token(), guest.userId()), 200);

		assertThat(ApiJson.keys(data)).hasSize(7);
		assertThat(data.get("staminaLevel").stringValue()).isEqualTo("NORMAL");
		for (String key : new String[] {"travelStyle", "foodPref", "mobilityPref", "interests"}) {
			assertThat(data.has(key)).as(key).isTrue();
			assertThat(data.get(key).isNull()).as(key).isTrue();
		}
		assertThat(data.get("userId").stringValue()).isEqualTo(guest.userId());
	}

	@Test
	@DisplayName("AC-I9 DB 값 '자차'·'대중교통'·'적극적' 이 PRIVATE_CAR·PUBLIC_TRANSPORT·ACTIVE 로 나온다")
	void enumRoundTripFromDbValues() throws Exception {
		Caller guest = newGuest();
		insertProfile(guest.userId(), "적극적", null, null, "대중교통", null);

		JsonNode data = ApiJson.successData(getProfile(guest.token(), guest.userId()), 200);

		assertThat(data.get("staminaLevel").stringValue()).isEqualTo("ACTIVE");
		assertThat(data.get("mobilityPref").stringValue()).isEqualTo("PUBLIC_TRANSPORT");
	}

	// ---- J. USR-03

	@Test
	@DisplayName("AC-J1·L3 프로필이 없는 사용자가 계약 body 로 PUT: 200, 7키, 5필드는 요청과 같고 userId 는 path 값, DB 에는 한글 값으로 정확히 1행")
	void createsProfileFromContractBody() throws Exception {
		Caller guest = newGuest();
		String body = contractNode(PROFILE_PUT_CONTRACT, "/request/body").toString();

		MvcResult result = putProfile(guest.token(), guest.userId(), body);

		JsonNode data = ApiJson.successData(result, 200);
		assertMatchesProfileContract(data, contractNode(PROFILE_PUT_CONTRACT, "/responses/200/data"), guest.userId());
		assertThat(countProfiles(guest.userId())).isEqualTo(1);
		Map<String, Object> row = profileRow(guest.userId());
		assertThat(row.get("stamina_level")).isEqualTo("가볍게");
		assertThat(row.get("mobility_pref")).isEqualTo("자차");
		assertThat(row.get("travel_style")).isEqualTo("힐링,사진");
		assertThat(row.get("food_pref")).isEqualTo("한식");
		assertThat(row.get("interests")).isEqualTo("역사,문화,사진");
	}

	@Test
	@DisplayName("AC-J2·J12 값을 바꿔 PUT 을 두 번 하면 두 번째 값으로 갱신되고 행은 1개, created_at 은 그대로, updatedAt 은 첫 응답 이상이다")
	void secondPutUpdatesSameRow() throws Exception {
		Caller guest = newGuest();
		JsonNode first = ApiJson.successData(putProfile(guest.token(), guest.userId(), FULL_BODY), 200);
		Object createdAt = profileRow(guest.userId()).get("created_at");

		JsonNode second = ApiJson.successData(putProfile(guest.token(), guest.userId(),
				"{\"staminaLevel\":\"ACTIVE\",\"travelStyle\":\"액티비티\",\"foodPref\":\"중식\","
						+ "\"mobilityPref\":\"PUBLIC_TRANSPORT\",\"interests\":\"자연\"}"), 200);

		assertThat(countProfiles(guest.userId())).isEqualTo(1);
		assertThat(second.get("staminaLevel").stringValue()).isEqualTo("ACTIVE");
		assertThat(second.get("mobilityPref").stringValue()).isEqualTo("PUBLIC_TRANSPORT");
		Map<String, Object> row = profileRow(guest.userId());
		assertThat(row.get("stamina_level")).isEqualTo("적극적");
		assertThat(row.get("mobility_pref")).isEqualTo("대중교통");
		assertThat(row.get("travel_style")).isEqualTo("액티비티");
		assertThat(row.get("created_at")).isEqualTo(createdAt);
		assertThat(instantOf(second)).isAfterOrEqualTo(instantOf(first));
	}

	@Test
	@DisplayName("AC-J12 같은 body 를 두 번 PUT 해도 두 번 모두 200 이고 행은 1개다")
	void putIsIdempotent() throws Exception {
		Caller guest = newGuest();

		JsonNode first = ApiJson.successData(putProfile(guest.token(), guest.userId(), FULL_BODY), 200);
		JsonNode second = ApiJson.successData(putProfile(guest.token(), guest.userId(), FULL_BODY), 200);

		assertThat(without(second, "updatedAt")).isEqualTo(without(first, "updatedAt"));
		assertThat(countProfiles(guest.userId())).isEqualTo(1);
	}

	@Test
	@DisplayName("AC-J3 전체 교체: 5필드를 채운 뒤 {\"foodPref\":\"한식\"} 만 PUT 하면 나머지 4필드는 null, {} 를 PUT 하면 5필드 모두 null 이고 행은 유지된다")
	void putReplacesAllFiveFields() throws Exception {
		Caller guest = newGuest();
		ApiJson.successData(putProfile(guest.token(), guest.userId(), FULL_BODY), 200);

		JsonNode onlyFood = ApiJson.successData(putProfile(guest.token(), guest.userId(), "{\"foodPref\":\"한식\"}"), 200);

		assertThat(onlyFood.get("foodPref").stringValue()).isEqualTo("한식");
		for (String key : new String[] {"staminaLevel", "travelStyle", "mobilityPref", "interests"}) {
			assertThat(onlyFood.get(key).isNull()).as(key).isTrue();
		}
		Map<String, Object> row = profileRow(guest.userId());
		assertThat(row.get("stamina_level")).isNull();
		assertThat(row.get("travel_style")).isNull();
		assertThat(row.get("mobility_pref")).isNull();
		assertThat(row.get("interests")).isNull();
		assertThat(row.get("food_pref")).isEqualTo("한식");

		JsonNode emptied = ApiJson.successData(putProfile(guest.token(), guest.userId(), "{}"), 200);

		assertThat(emptied.get("foodPref").isNull()).isTrue();
		assertThat(countProfiles(guest.userId())).isEqualTo(1);
		assertThat(profileRow(guest.userId()).get("food_pref")).isNull();
	}

	@Test
	@DisplayName("AC-J4 null 을 명시한 필드는 null 로 저장되고 생략과 같다")
	void explicitNullClearsFields() throws Exception {
		Caller guest = newGuest();
		ApiJson.successData(putProfile(guest.token(), guest.userId(), FULL_BODY), 200);

		JsonNode data = ApiJson.successData(putProfile(guest.token(), guest.userId(),
				"{\"staminaLevel\":null,\"interests\":null,\"foodPref\":\"한식\"}"), 200);

		assertThat(data.get("staminaLevel").isNull()).isTrue();
		assertThat(data.get("interests").isNull()).isTrue();
		assertThat(data.get("travelStyle").isNull()).isTrue();
		assertThat(profileRow(guest.userId()).get("stamina_level")).isNull();
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"{\"staminaLevel\":\"SUPER\"}", "{\"staminaLevel\":\"light\"}",
			"{\"staminaLevel\":\"가볍게\"}", "{\"mobilityPref\":\"GROUP_BUS\"}", "{\"mobilityPref\":\"WALK\"}"})
	@DisplayName("AC-J5·J6·L4 enum 허용값 밖(GROUP_BUS 포함)은 400(계약 기본 문구, 입력값 미포함), 기존 프로필은 그대로이고 신규 사용자라면 행이 생기지 않는다")
	void enumErrorsAreRejectedWithoutChange(String body) throws Exception {
		Caller existing = newGuest();
		Caller fresh = newGuest();
		insertProfile(existing.userId(), "가볍게", "힐링", "한식", "자차", "역사");
		Map<String, Object> rowBefore = profileRow(existing.userId());

		MvcResult onExisting = putProfile(existing.token(), existing.userId(), body);
		MvcResult onFresh = putProfile(fresh.token(), fresh.userId(), body);

		ContractAssertions.assertContractError(onExisting, ErrorCode.INVALID_REQUEST, PROFILE_PUT_CONTRACT,
				"/responses/400");
		ContractAssertions.assertContractError(onFresh, ErrorCode.INVALID_REQUEST, PROFILE_PUT_CONTRACT,
				"/responses/400");
		assertThat(ApiJson.bodyText(onExisting)).doesNotContain("SUPER", "GROUP_BUS", "WALK");
		assertThat(profileRow(existing.userId())).isEqualTo(rowBefore);
		assertThat(countProfiles(fresh.userId())).isZero();
	}

	@Test
	@DisplayName("AC-J7 body 가 없으면 400")
	void missingBodyIsBadRequest() throws Exception {
		Caller guest = newGuest();

		MvcResult result = mockMvc.perform(withToken(put(USERS_URL + "/" + guest.userId() + "/profile"), guest.token())
				.contentType(MediaType.APPLICATION_JSON)).andReturn();

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INVALID_REQUEST);
		assertThat(countProfiles(guest.userId())).isZero();
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"{", "not json", "{\"travelStyle\":{\"a\":1}}", "{\"interests\":[\"a\"]}"})
	@DisplayName("AC-J7 깨진 JSON·문자열 자리의 객체/배열은 400 이고 행이 생기지 않는다")
	void malformedBodiesAreBadRequest(String body) throws Exception {
		Caller guest = newGuest();

		MvcResult result = putProfile(guest.token(), guest.userId(), body);

		ApiJson.errorWithDefaultMessage(result, ErrorCode.INVALID_REQUEST);
		assertThat(countProfiles(guest.userId())).isZero();
	}

	@Test
	@DisplayName("AC-J7 Content-Type 이 text/plain 이면 415 UNSUPPORTED_MEDIA_TYPE")
	void nonJsonContentTypeIsUnsupportedMediaType() throws Exception {
		Caller guest = newGuest();

		MvcResult result = mockMvc.perform(withToken(put(USERS_URL + "/" + guest.userId() + "/profile"), guest.token())
				.contentType(MediaType.TEXT_PLAIN).content(FULL_BODY)).andReturn();

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNSUPPORTED_MEDIA_TYPE);
		assertThat(countProfiles(guest.userId())).isZero();
	}

	@Test
	@DisplayName("AC-J8·L4 남의 userId 에 PUT 하면 403 이고 A 의 프로필은 불변. 존재하지 않는 userId 는 404 이고 행이 생기지 않는다")
	void otherAndUnknownUsersAreRejected() throws Exception {
		Caller owner = newGuest();
		Caller intruder = newGuest();
		insertProfile(owner.userId(), "가볍게", "힐링", "한식", "자차", "역사");
		Map<String, Object> rowBefore = profileRow(owner.userId());
		String unknownUserId = UUID.randomUUID().toString();

		MvcResult forbidden = putProfile(intruder.token(), owner.userId(), FULL_BODY);
		MvcResult notFound = putProfile(intruder.token(), unknownUserId, FULL_BODY);

		ContractAssertions.assertContractError(forbidden, ErrorCode.FORBIDDEN, PROFILE_PUT_CONTRACT, "/responses/403");
		ContractAssertions.assertContractError(notFound, ErrorCode.USER_NOT_FOUND, PROFILE_PUT_CONTRACT,
				"/responses/404");
		assertThat(profileRow(owner.userId())).isEqualTo(rowBefore);
		assertThat(countProfiles(unknownUserId)).isZero();
		assertThat(countProfiles(intruder.userId())).isZero();
	}

	@Test
	@DisplayName("AC-J9·L4 토큰 없음 + 잘못된 body 는 401, 남의 userId + enum 오류 body 는 400(형식 검증이 존재·소유권보다 먼저), 없는 userId + 유효 body 는 404")
	void errorPrecedence() throws Exception {
		Caller owner = newGuest();
		Caller intruder = newGuest();

		MvcResult noToken = putProfile(null, owner.userId(), "{\"staminaLevel\":\"SUPER\"}");
		MvcResult badBodyOnOthers = putProfile(intruder.token(), owner.userId(), "{\"staminaLevel\":\"SUPER\"}");
		MvcResult unknown = putProfile(intruder.token(), UUID.randomUUID().toString(), "{}");

		ContractAssertions.assertContractError(noToken, ErrorCode.UNAUTHORIZED, PROFILE_PUT_CONTRACT,
				"/responses/401");
		ApiJson.errorWithDefaultMessage(badBodyOnOthers, ErrorCode.INVALID_REQUEST);
		ApiJson.errorWithDefaultMessage(unknown, ErrorCode.USER_NOT_FOUND);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-J9 만료·위조 토큰으로 PUT 하면 401 이고 행이 생기지 않는다")
	void putWithBadTokensIsUnauthorized(String description, String token) throws Exception {
		Caller guest = newGuest();

		ApiJson.errorWithDefaultMessage(putProfile(token, guest.userId(), FULL_BODY), ErrorCode.UNAUTHORIZED);
		assertThat(countProfiles(guest.userId())).isZero();
	}

	@Test
	@DisplayName("AC-J10 body 의 userId(다른 사용자)·createdAt·updatedAt 은 무시되고 path 사용자의 프로필만 바뀐다")
	void unknownBodyFieldsAreIgnored() throws Exception {
		Caller guest = newGuest();
		Caller other = newGuest();
		String body = "{\"foodPref\":\"한식\",\"userId\":\"" + other.userId() + "\","
				+ "\"createdAt\":\"2001-01-01T00:00:00Z\",\"updatedAt\":\"2001-01-01T00:00:00Z\"}";

		JsonNode data = ApiJson.successData(putProfile(guest.token(), guest.userId(), body), 200);

		assertThat(data.get("userId").stringValue()).isEqualTo(guest.userId());
		assertThat(instantOf(data).getEpochSecond()).isGreaterThan(OffsetDateTime.parse("2001-01-02T00:00:00Z")
				.toInstant().getEpochSecond());
		assertThat(countProfiles(guest.userId())).isEqualTo(1);
		assertThat(countProfiles(other.userId())).isZero();
	}

	@Test
	@DisplayName("AC-J11 자유 텍스트(공백 낀 태그, 매우 긴 문자열)는 검증·정규화 없이 그대로 저장·반환된다")
	void freeTextIsStoredAsIs() throws Exception {
		Caller guest = newGuest();
		String longText = "가".repeat(5000);
		String body = "{\"travelStyle\":\"힐링, 사진 \",\"foodPref\":\"" + longText + "\",\"interests\":\" 역사 \"}";

		JsonNode data = ApiJson.successData(putProfile(guest.token(), guest.userId(), body), 200);

		assertThat(data.get("travelStyle").stringValue()).isEqualTo("힐링, 사진 ");
		assertThat(data.get("foodPref").stringValue()).isEqualTo(longText);
		assertThat(data.get("interests").stringValue()).isEqualTo(" 역사 ");
		assertThat(profileRow(guest.userId()).get("food_pref")).isEqualTo(longText);
	}

	@Test
	@DisplayName("AC-J13 PUT 응답은 updatedAt 을 뺀 6키 값이 직후 GET 응답과 같다")
	void putResponseMatchesFollowingGet() throws Exception {
		Caller guest = newGuest();

		JsonNode put = ApiJson.successData(putProfile(guest.token(), guest.userId(), FULL_BODY), 200);
		JsonNode got = ApiJson.successData(getProfile(guest.token(), guest.userId()), 200);

		assertThat(without(got, "updatedAt")).isEqualTo(without(put, "updatedAt"));
		assertThat(instantOf(got).toEpochMilli()).isCloseTo(instantOf(put).toEpochMilli(),
				Offset.offset(1000L));
	}

	@Test
	@DisplayName("게스트 토큰으로 PUT 한 프로필은 회원 승격 후 새 토큰으로 같은 userId 로 조회된다(승격 연속성)")
	void profileSurvivesUpgrade() throws Exception {
		Caller guest = newGuest();
		ApiJson.successData(putProfile(guest.token(), guest.userId(), FULL_BODY), 200);

		Caller member = upgrade(guest);

		assertThat(member.userId()).isEqualTo(guest.userId());
		JsonNode data = ApiJson.successData(getProfile(member.token(), member.userId()), 200);
		assertThat(data.get("foodPref").stringValue()).isEqualTo("한식");
		assertThat(JwtTestSupport.decode(member.token()).getSubject()).isEqualTo(guest.userId());
	}
}
