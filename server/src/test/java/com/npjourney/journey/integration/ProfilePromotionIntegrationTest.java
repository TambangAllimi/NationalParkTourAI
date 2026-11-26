package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * 종료 → 프로필 승격 → prefill 흐름(AC-MG-P13~P17·P20·P23, T1 승격 후, T3, 통합). 같은 태그·같은 이동수단의 세션을 가진
 * Journey 3개째를 API 로 종료하는 요청에서 승격이 일어난다. 승격 실패 격리(P18)와 REQUIRES_NEW(P19)는 별도 클래스가 맡는다.
 */
@DisplayName("프로필 승격 (통합: 실제 Security·PostgreSQL, 종료 PATCH → user_profile → prefill)")
class ProfilePromotionIntegrationTest extends ProfilePromotionIntegrationSupport {

	// ---- P13 기준 도달 ----

	@Test
	@DisplayName("AC-MG-P13 같은 태그·이동수단의 Journey 2개를 종료하면 프로필 행이 없고(2회 미만), 3번째를 종료하면 같은 응답 직후 행이 생겨 travel_style='사진 위주', mobility_pref='자차'")
	void thirdCompletionCreatesTheProfile() throws Exception {
		Caller owner = newGuest();

		runAndComplete(owner, PHOTO, DB_PRIVATE_CAR);
		assertThat(countProfiles(owner.userId())).as("1개 종료 뒤").isZero();
		runAndComplete(owner, PHOTO, DB_PRIVATE_CAR);
		assertThat(countProfiles(owner.userId())).as("2개 종료 뒤 — 기준 미만이라 행을 만들지 않는다").isZero();
		runAndComplete(owner, PHOTO, DB_PRIVATE_CAR);

		Map<String, Object> row = profileRow(owner.userId());
		assertThat(row).as("3개 종료 뒤 프로필 행").isNotNull();
		assertThat(row.get("travel_style")).isEqualTo(PHOTO);
		assertThat(row.get("mobility_pref")).isEqualTo(DB_PRIVATE_CAR);
		assertThat(row.get("stamina_level")).isNull();
		assertThat(row.get("food_pref")).isNull();
		assertThat(row.get("interests")).isNull();
	}

	@Test
	@DisplayName("AC-MG-P17 이미 종료된 2개 + API 로 종료하는 3번째 — 방금 종료한 Journey 가 집계에 포함돼 그 요청에서 승격된다")
	void justCompletedJourneyIsIncludedInTheCount() throws Exception {
		Caller owner = newGuest();
		insertCompleted(owner.userId(), 2, PHOTO, DB_PRIVATE_CAR);
		assertThat(countProfiles(owner.userId())).isZero();

		runAndComplete(owner, PHOTO, DB_PRIVATE_CAR);

		assertThat(profileRow(owner.userId())).isNotNull();
		assertThat(profileRow(owner.userId()).get("travel_style")).isEqualTo(PHOTO);
	}

	@Test
	@DisplayName("AC-MG-P13 태그는 3회 반복됐지만 이동수단은 3:3 으로 갈리면 태그만 승격하고 mobility_pref 는 NULL 이다")
	void tiedTransportPromotesOnlyTheTag() throws Exception {
		Caller owner = newGuest();
		insertCompleted(owner.userId(), 2, PHOTO, DB_PRIVATE_CAR);
		insertCompleted(owner.userId(), 3, PHOTO, DB_PUBLIC_TRANSPORT);

		runAndComplete(owner, PHOTO, DB_PRIVATE_CAR);

		Map<String, Object> row = profileRow(owner.userId());
		assertThat(row).as("프로필 행").isNotNull();
		assertThat(row.get("travel_style")).isEqualTo(PHOTO);
		assertThat(row.get("mobility_pref")).as("3:3 동률이라 이동수단은 승격하지 않는다").isNull();
	}

	@Test
	@DisplayName("AC-MG-P13 이동수단만 3회 반복되고 태그가 없으면 이동수단만 승격하고 travel_style 은 NULL 이다(승격할 값이 있으면 행을 만든다)")
	void onlyTheTransportIsPromotedWhenNoTagRepeats() throws Exception {
		Caller owner = newGuest();
		insertCompleted(owner.userId(), 2, null, DB_PUBLIC_TRANSPORT);

		runAndComplete(owner, null, DB_PUBLIC_TRANSPORT);

		Map<String, Object> row = profileRow(owner.userId());
		assertThat(row).as("프로필 행").isNotNull();
		assertThat(row.get("travel_style")).isNull();
		assertThat(row.get("mobility_pref")).isEqualTo(DB_PUBLIC_TRANSPORT);
	}

	// ---- P14 기존 값 보존 ----

	@Test
	@DisplayName("AC-MG-P14 프로필의 mobilityPref=대중교통·travelStyle='힐링'·나머지 값이 있을 때 자차·'사진 위주' 3회 승격 → mobilityPref 불변, travelStyle='힐링,사진 위주', 나머지 불변")
	void existingValuesAreNotOverwritten() throws Exception {
		Caller owner = newGuest();
		insertProfile(owner.userId(), "가볍게", "힐링", "한식", DB_PUBLIC_TRANSPORT, "역사,문화");
		insertCompleted(owner.userId(), 2, PHOTO, DB_PRIVATE_CAR);

		runAndComplete(owner, PHOTO, DB_PRIVATE_CAR);

		Map<String, Object> row = profileRow(owner.userId());
		assertThat(row.get("mobility_pref")).as("이동수단은 칸이 비었을 때만 채운다").isEqualTo(DB_PUBLIC_TRANSPORT);
		assertThat(row.get("travel_style")).isEqualTo("힐링,사진 위주");
		assertThat(row.get("stamina_level")).isEqualTo("가볍게");
		assertThat(row.get("food_pref")).isEqualTo("한식");
		assertThat(row.get("interests")).isEqualTo("역사,문화");
	}

	// ---- P15 중복 태그 없음 ----

	@Test
	@DisplayName("AC-MG-P15 프로필 travelStyle 에 이미 '사진 위주'가 있으면 승격 후에도 문자열이 그대로다(한 번만). 비어 있던 이동수단만 채워지고 이후 종료를 반복해도 같다")
	void existingTagIsNeverDuplicated() throws Exception {
		Caller owner = newGuest();
		insertProfile(owner.userId(), null, " 사진 위주 ", null, null, null);
		insertCompleted(owner.userId(), 2, PHOTO, DB_PRIVATE_CAR);

		runAndComplete(owner, PHOTO, DB_PRIVATE_CAR);
		Map<String, Object> afterThird = profileRow(owner.userId());
		runAndComplete(owner, PHOTO, DB_PRIVATE_CAR);
		Map<String, Object> afterFourth = profileRow(owner.userId());

		assertThat(afterThird.get("travel_style")).as("기존 표기 그대로, 중복 없음").isEqualTo(" 사진 위주 ");
		assertThat(afterThird.get("mobility_pref")).as("빈 칸이던 이동수단은 채워진다").isEqualTo(DB_PRIVATE_CAR);
		assertThat(afterFourth.get("travel_style")).isEqualTo(" 사진 위주 ");
		assertThat(afterFourth.get("mobility_pref")).isEqualTo(DB_PRIVATE_CAR);
	}

	// ---- P16 집계 범위 ----

	@Test
	@DisplayName("AC-MG-P16 집계는 본인의 COMPLETED 만 센다: 다른 사용자의 종료·본인의 계획중/진행중·세션 없는 종료 Journey 는 세지 않는다")
	void onlyOwnCompletedJourneysWithASessionAreCounted() throws Exception {
		Caller owner = newGuest();
		Caller other = newGuest();
		insertCompleted(owner.userId(), 1, PHOTO, DB_PRIVATE_CAR);
		journeyWithSession(owner.userId(), LABEL_PLANNING, PHOTO, DB_PRIVATE_CAR);
		journeyWithSession(owner.userId(), LABEL_IN_PROGRESS, PHOTO, DB_PRIVATE_CAR);
		insertJourney(owner.userId(), null, LABEL_COMPLETED);
		insertCompleted(other.userId(), 5, PHOTO, DB_PRIVATE_CAR);

		runAndComplete(owner, PHOTO, DB_PRIVATE_CAR);
		assertThat(countProfiles(owner.userId())).as("본인의 세션 있는 종료는 2개뿐이라 승격 없음").isZero();
		assertThat(countProfiles(other.userId())).as("다른 사용자는 건드리지 않는다").isZero();
		runAndComplete(owner, PHOTO, DB_PRIVATE_CAR);

		assertThat(profileRow(owner.userId())).as("본인의 세션 있는 종료가 3개가 되면 승격").isNotNull();
		assertThat(profileRow(owner.userId()).get("travel_style")).isEqualTo(PHOTO);
		assertThat(countProfiles(other.userId())).as("승격은 종료한 본인에게만").isZero();
	}

	// ---- P20 prefill 반영 ----

	@Test
	@DisplayName("AC-MG-P20 승격 후 USR-04 prefill 의 profile.travelStyle·mobilityPref 가 승격 결과이고 키 집합(profile 7키 + lastSession)은 그대로, 타인 토큰은 403 이다")
	void prefillReflectsThePromotion() throws Exception {
		Caller owner = newGuest();
		Caller stranger = newGuest();
		insertCompleted(owner.userId(), 2, PHOTO, DB_PRIVATE_CAR);
		runAndComplete(owner, PHOTO, DB_PRIVATE_CAR);

		JsonNode data = ApiJson.successData(getPrefill(owner.token(), owner.userId()), 200);

		assertThat(ApiJson.keys(data)).containsExactly("lastSession", "profile");
		JsonNode profile = data.get("profile");
		assertThat(ApiJson.keys(profile)).containsExactly("foodPref", "interests", "mobilityPref", "staminaLevel",
				"travelStyle", "updatedAt", "userId");
		assertThat(profile.get("travelStyle").stringValue()).isEqualTo(PHOTO);
		assertThat(profile.get("mobilityPref").stringValue()).isEqualTo("PRIVATE_CAR");
		assertThat(profile.get("userId").stringValue()).isEqualTo(owner.userId());
		ApiJson.errorWithDefaultMessage(getPrefill(stranger.token(), owner.userId()), ErrorCode.FORBIDDEN);
	}

	@Test
	@DisplayName("AC-MG-P20 승격 전에는 프로필 행이 없어 prefill.profile 이 7필드 모두 null 이고, 승격 직후에는 값이 채워진다")
	void prefillChangesFromEmptyToPromoted() throws Exception {
		Caller owner = newGuest();
		insertCompleted(owner.userId(), 2, PHOTO, DB_PRIVATE_CAR);

		JsonNode before = ApiJson.successData(getPrefill(owner.token(), owner.userId()), 200).get("profile");
		runAndComplete(owner, PHOTO, DB_PRIVATE_CAR);
		JsonNode after = ApiJson.successData(getPrefill(owner.token(), owner.userId()), 200).get("profile");

		assertThat(before.get("travelStyle").isNull()).isTrue();
		assertThat(before.get("mobilityPref").isNull()).isTrue();
		assertThat(after.get("travelStyle").stringValue()).isEqualTo(PHOTO);
		assertThat(after.get("mobilityPref").stringValue()).isEqualTo("PRIVATE_CAR");
	}

	// ---- P23 USR-03 과 독립 ----

	@Test
	@DisplayName("AC-MG-P23 USR-03 PUT 은 승격과 독립으로 전체 교체한다: 승격된 값도 PUT 이 지우면 지워진다")
	void putReplacesPromotedValuesCompletely() throws Exception {
		Caller owner = newGuest();
		insertCompleted(owner.userId(), 2, PHOTO, DB_PRIVATE_CAR);
		runAndComplete(owner, PHOTO, DB_PRIVATE_CAR);
		JsonNode promoted = ApiJson.successData(getProfile(owner.token(), owner.userId()), 200);
		assertThat(promoted.get("travelStyle").stringValue()).as("승격된 값").isEqualTo(PHOTO);

		JsonNode replaced = ApiJson.successData(putProfile(owner.token(), owner.userId(),
				"{\"staminaLevel\":\"ACTIVE\",\"foodPref\":\"분식\"}"), 200);

		assertThat(replaced.get("travelStyle").isNull()).isTrue();
		assertThat(replaced.get("mobilityPref").isNull()).isTrue();
		assertThat(replaced.get("staminaLevel").stringValue()).isEqualTo("ACTIVE");
		assertThat(profileRow(owner.userId()).get("travel_style")).isNull();
		assertThat(profileRow(owner.userId()).get("mobility_pref")).isNull();
	}

	@Test
	@DisplayName("AC-MG-P23 승격 결과를 읽는 API 는 본인 한정 규칙을 따른다: 남의 프로필 403, 없는 사용자 404, 토큰 없음 401")
	void promotedProfileIsStillOwnerOnly() throws Exception {
		Caller owner = newGuest();
		Caller stranger = newGuest();
		insertCompleted(owner.userId(), 2, PHOTO, DB_PRIVATE_CAR);
		runAndComplete(owner, PHOTO, DB_PRIVATE_CAR);
		assertThat(profileRow(owner.userId())).as("승격되어 있다").isNotNull();

		MvcResult forbidden = getProfile(stranger.token(), owner.userId());
		MvcResult notFound = getProfile(owner.token(), UUID.randomUUID().toString());
		MvcResult unauthorized = getProfile(null, owner.userId());

		ApiJson.errorWithDefaultMessage(forbidden, ErrorCode.FORBIDDEN);
		assertThat(ApiJson.bodyText(forbidden)).doesNotContain(PHOTO);
		ApiJson.errorWithDefaultMessage(notFound, ErrorCode.USER_NOT_FOUND);
		ApiJson.errorWithDefaultMessage(unauthorized, ErrorCode.UNAUTHORIZED);
	}

	// ---- T1 승격 후, T3 ----

	@Test
	@DisplayName("AC-MG-T1 승격이 일어난 종료 요청 뒤 GET /journeys/{id} 의 모든 시각(createdAt·updatedAt·timing·items)이 +09:00 이다")
	void journeyTimestampsStayKoreanAfterPromotion() throws Exception {
		Caller owner = newGuest();
		insertCompleted(owner.userId(), 2, PHOTO, DB_PRIVATE_CAR);
		UUID third = runAndComplete(owner, PHOTO, DB_PRIVATE_CAR);
		assertThat(profileRow(owner.userId())).as("승격이 일어났다").isNotNull();

		JsonNode data = ApiJson.successData(getJourney(owner.token(), third.toString()), 200);

		assertThat(data.get("status").stringValue()).isEqualTo("COMPLETED");
		assertThat(data.get("createdAt").stringValue()).endsWith(KST_SUFFIX);
		assertThat(data.get("updatedAt").stringValue()).endsWith(KST_SUFFIX);
		assertThat(data.get("timing").get("departureTime").stringValue()).endsWith(KST_SUFFIX);
		assertThat(data.get("items").get(0).get("arrivalTime").stringValue()).endsWith(KST_SUFFIX);
		assertAllTimestampsAreKst(data);
	}

	@Test
	@DisplayName("AC-MG-T3 승격 후 USR-02/04 profile.updatedAt 의 직렬화 형식(OffsetDateTime ISO-8601, 같은 오프셋 표기)이 USR-03 으로 만든 프로필과 같다")
	void promotedProfileUpdatedAtHasTheSameFormat() throws Exception {
		Caller promoted = newGuest();
		Caller viaPut = newGuest();
		insertCompleted(promoted.userId(), 2, PHOTO, DB_PRIVATE_CAR);
		runAndComplete(promoted, PHOTO, DB_PRIVATE_CAR);
		ApiJson.successData(putProfile(viaPut.token(), viaPut.userId(), "{\"foodPref\":\"한식\"}"), 200);
		// PUT 응답은 메모리의 @UpdateTimestamp 값(JVM 시간대 오프셋)이라 기준으로 쓰지 않고, 승격 쪽과 같은 DB 읽기 경로(GET)로 잡는다.
		String reference = ApiJson.successData(getProfile(viaPut.token(), viaPut.userId()), 200)
				.get("updatedAt").stringValue();

		JsonNode profile = ApiJson.successData(getProfile(promoted.token(), promoted.userId()), 200);
		JsonNode prefillProfile = ApiJson.successData(getPrefill(promoted.token(), promoted.userId()), 200)
				.get("profile");

		assertThat(profile.get("updatedAt").isString()).as("승격된 프로필이 있어야 updatedAt 이 문자열이다").isTrue();
		String actual = profile.get("updatedAt").stringValue();
		assertThat(shapeOf(actual)).isEqualTo(shapeOf(reference));
		assertThat(offsetOf(actual)).isEqualTo(offsetOf(reference));
		assertThat(prefillProfile.get("updatedAt").stringValue()).isEqualTo(actual);
	}

	/** 숫자를 모두 d 로 바꾼 모양(소수 자릿수는 값에 따라 달라지므로 소수부는 하나로 본다). */
	private static String shapeOf(String timestamp) {
		return timestamp.replaceAll("\\.\\d+", ".f").replaceAll("\\d", "d");
	}

	private static String offsetOf(String timestamp) {
		return timestamp.endsWith("Z") ? "Z" : timestamp.substring(timestamp.length() - 6);
	}
}
