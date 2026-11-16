package com.npjourney.record.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.session.support.ContractAssertions;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * PHO-02 자동 매칭(C1~C8)과 PHO-03·04 수동 매칭·메모(D1~D5). 항목은 2026-10-17 10:00~11:00(+09:00) 기준, 좌표는
 * {@link #LAT}/{@link #LNG} 에서 북쪽으로만 옮긴다. 사진 행은 JdbcTemplate 으로 직접 넣는다.
 */
@DisplayName("PHO-02~04 자동·수동 매칭과 메모 (통합: C1~C8, D1~D5)")
class PhotoMatchIntegrationTest extends PhotoIntegrationSupport {

	private static final double LAT = 35.4900;
	private static final double LNG = 126.8800;
	private static final String MSG_ITEM_REQUIRED = "journeyItemId: 필수 입력입니다.";
	private static final String MSG_MEMO_TOO_LONG = "memo: 메모는 255자 이하여야 합니다.";

	private long standardItem(UUID journeyId, int seqNo, double lat) {
		return insertItem(journeyId, seqNo, CATEGORY_SIGHTSEEING, lat, LNG, at(10, 0), at(11, 0));
	}

	private JsonNode autoMatchData(Caller owner, UUID journeyId) throws Exception {
		return ApiJson.successData(autoMatch(owner.token(), journeyId.toString()), 200);
	}

	private static JsonNode photoIn(JsonNode list, long photoId) {
		for (JsonNode photo : list) {
			if (photo.get("photoId").longValue() == photoId) {
				return photo;
			}
		}
		throw new AssertionError("응답에 photoId " + photoId + " 가 없다: " + list);
	}

	private static List<Long> photoIds(JsonNode list) {
		List<Long> ids = new ArrayList<>();
		list.forEach(photo -> ids.add(photo.get("photoId").longValue()));
		return ids;
	}

	private void assertAuto(JsonNode list, long photoId, long itemId) {
		JsonNode photo = photoIn(list, photoId);
		assertThat(photo.get("matchStatus").stringValue()).as("photo %d", photoId).isEqualTo("AUTO");
		assertThat(photo.get("journeyItemId").longValue()).as("photo %d", photoId).isEqualTo(itemId);
		Map<String, Object> row = photoRow(photoId);
		assertThat(row.get("match_status")).isEqualTo("auto");
		assertThat(((Number) row.get("journey_item_id")).longValue()).isEqualTo(itemId);
	}

	private void assertUnmatched(JsonNode list, long photoId) {
		JsonNode photo = photoIn(list, photoId);
		assertThat(photo.get("matchStatus").stringValue()).as("photo %d", photoId).isEqualTo("UNMATCHED");
		assertThat(photo.get("journeyItemId").isNull()).as("photo %d", photoId).isTrue();
		assertThat(photoRow(photoId).get("match_status")).isEqualTo("unmatched");
	}

	// ---- C ----

	@Test
	@DisplayName("C1 시간창 안·거리 안(100m) → AUTO, 해당 항목. 응답 원소 키가 계약(photo.automatch.json)과 같다")
	void matchesInsideWindowAndDistance() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);
		long itemId = standardItem(journeyId, 1, LAT);
		long photoId = insertUnmatched(journeyId, at(10, 30), northLat(LAT, 100), LNG);

		MvcResult result = autoMatch(owner.token(), journeyId.toString());

		JsonNode data = ApiJson.successData(result, 200);
		assertAuto(data, photoId, itemId);
		assertThat(ApiJson.keys(data.get(0)))
				.isEqualTo(ApiJson.contractKeys("photo.automatch.json", "/responses/200/data/0"));
	}

	@Test
	@DisplayName("C2 slack 경계: 도착 정확히 30분 전은 매칭, 31분 전·출발 31분 뒤는 미매칭")
	void timeSlackBoundary() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);
		long itemId = standardItem(journeyId, 1, LAT);
		long onEdge = insertUnmatched(journeyId, at(9, 30), LAT, LNG);
		long tooEarly = insertUnmatched(journeyId, at(9, 29), LAT, LNG);
		long tooLate = insertUnmatched(journeyId, at(11, 31), LAT, LNG);

		JsonNode data = autoMatchData(owner, journeyId);

		assertAuto(data, onEdge, itemId);
		assertUnmatched(data, tooEarly);
		assertUnmatched(data, tooLate);
	}

	@Test
	@DisplayName("C3 거리: 일반 항목 501m 미매칭, TRAIL 항목 2,900m 매칭·3,100m 미매칭")
	void distanceThresholds() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);
		standardItem(journeyId, 1, LAT);
		long trailId = insertItem(journeyId, 2, CATEGORY_TRAIL, LAT, LNG, at(13, 0), at(14, 0));
		long general501 = insertUnmatched(journeyId, at(10, 30), northLat(LAT, 501), LNG);
		long trail2900 = insertUnmatched(journeyId, at(13, 30), northLat(LAT, 2_900), LNG);
		long trail3100 = insertUnmatched(journeyId, at(13, 40), northLat(LAT, 3_100), LNG);

		JsonNode data = autoMatchData(owner, journeyId);

		assertUnmatched(data, general501);
		assertAuto(data, trail2900, trailId);
		assertUnmatched(data, trail3100);
	}

	@Test
	@DisplayName("C4 촬영시간 없음 또는 GPS 없음 → UNMATCHED")
	void requiresTimeAndGps() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);
		standardItem(journeyId, 1, LAT);
		long noTime = insertUnmatched(journeyId, null, LAT, LNG);
		long noGps = insertUnmatched(journeyId, at(10, 30), null, null);

		JsonNode data = autoMatchData(owner, journeyId);

		assertUnmatched(data, noTime);
		assertUnmatched(data, noGps);
		assertThat(photoIn(data, noGps).get("gpsAvailable").booleanValue()).isFalse();
		assertThat(photoIn(data, noTime).get("gpsAvailable").booleanValue()).isTrue();
	}

	@Test
	@DisplayName("C5 이미 MANUAL·AUTO 인 사진은 다른 항목이 규칙에 맞아도 그대로다")
	void keepsManualAndAuto() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);
		standardItem(journeyId, 1, LAT);
		long otherItem = insertItem(journeyId, 2, CATEGORY_SIGHTSEEING, northLat(LAT, 50_000), LNG, at(15, 0), at(16, 0));
		long manual = insertPhoto(journeyId, at(10, 30), LAT, LNG, "manual", otherItem, null);
		long auto = insertPhoto(journeyId, at(10, 40), LAT, LNG, "auto", otherItem, null);

		JsonNode data = autoMatchData(owner, journeyId);

		assertThat(photoIn(data, manual).get("matchStatus").stringValue()).isEqualTo("MANUAL");
		assertThat(photoIn(data, manual).get("journeyItemId").longValue()).isEqualTo(otherItem);
		assertThat(photoIn(data, auto).get("matchStatus").stringValue()).isEqualTo("AUTO");
		assertThat(photoIn(data, auto).get("journeyItemId").longValue()).isEqualTo(otherItem);
		assertThat(photoRow(manual).get("match_status")).isEqualTo("manual");
		assertThat(((Number) photoRow(auto).get("journey_item_id")).longValue()).isEqualTo(otherItem);
	}

	@Test
	@DisplayName("C6 후보 둘: 가까운 항목(100m < 200m)을 고르고, 같은 거리면 seqNo 작은 항목을 고른다")
	void nearestThenSeqNo() throws Exception {
		Caller owner = newGuest();
		UUID nearest = newJourney(owner);
		standardItem(nearest, 1, northLat(LAT, 200));
		long near = standardItem(nearest, 2, northLat(LAT, 100));
		long photoA = insertUnmatched(nearest, at(10, 30), LAT, LNG);
		UUID tie = newJourney(owner);
		standardItem(tie, 2, LAT);
		long first = standardItem(tie, 1, LAT);
		long photoB = insertUnmatched(tie, at(10, 30), northLat(LAT, 50), LNG);

		assertAuto(autoMatchData(owner, nearest), photoA, near);
		assertAuto(autoMatchData(owner, tie), photoB, first);
	}

	@Test
	@DisplayName("C7 응답은 이 Journey 의 사진 전체, takenAt 오름차순·null 맨 뒤·같으면 photoId 오름차순")
	void ordersAllPhotos() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);
		long noon = insertUnmatched(journeyId, at(12, 0), null, null);
		long noTime = insertUnmatched(journeyId, null, null, null);
		long tenA = insertUnmatched(journeyId, at(10, 0), null, null);
		long tenB = insertUnmatched(journeyId, at(10, 0), null, null);
		long manual = insertPhoto(journeyId, at(9, 0), null, null, "manual", standardItem(journeyId, 1, LAT), null);
		UUID otherJourney = newJourney(owner);
		insertUnmatched(otherJourney, at(8, 0), null, null);

		JsonNode data = autoMatchData(owner, journeyId);

		assertThat(photoIds(data)).containsExactly(manual, tenA, tenB, noon, noTime);
	}

	@Test
	@DisplayName("C7 사진이 없으면 data=[]")
	void emptyJourney() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);
		standardItem(journeyId, 1, LAT);

		JsonNode data = autoMatchData(owner, journeyId);

		assertThat(data.isArray()).isTrue();
		assertThat(data).isEmpty();
	}

	@Test
	@DisplayName("C8 도착·출발 시각이 없는 항목은 후보에서 빠진다(좌표 NULL 은 DB NOT NULL 이라 U1 에서만 검증)")
	void itemsWithoutTimesAreSkipped() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);
		insertItem(journeyId, 1, CATEGORY_SIGHTSEEING, LAT, LNG, null, null);
		insertItem(journeyId, 2, CATEGORY_SIGHTSEEING, LAT, LNG, at(10, 0), null);
		long photoId = insertUnmatched(journeyId, at(10, 30), LAT, LNG);

		assertUnmatched(autoMatchData(owner, journeyId), photoId);
	}

	// ---- D ----

	@Test
	@DisplayName("D1 같은 Journey 항목으로 수동 매칭 → 200 MANUAL, 이후 PHO-02 가 바꾸지 않는다. 응답 키가 계약(photo.match.json)과 같다")
	void manualMatchSticks() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);
		long ruleItem = standardItem(journeyId, 1, LAT);
		long chosen = insertItem(journeyId, 2, CATEGORY_SIGHTSEEING, northLat(LAT, 50_000), LNG, at(15, 0), at(16, 0));
		long photoId = insertUnmatched(journeyId, at(10, 30), LAT, LNG);

		MvcResult result = putMatchItem(owner.token(), photoId, chosen);

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(data.get("matchStatus").stringValue()).isEqualTo("MANUAL");
		assertThat(data.get("journeyItemId").longValue()).isEqualTo(chosen);
		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.contractKeys("photo.match.json", "/responses/200/data"));
		assertThat(photoRow(photoId).get("match_status")).isEqualTo("manual");

		JsonNode afterAuto = autoMatchData(owner, journeyId);
		assertThat(photoIn(afterAuto, photoId).get("journeyItemId").longValue()).isEqualTo(chosen);
		assertThat(photoIn(afterAuto, photoId).get("journeyItemId").longValue()).isNotEqualTo(ruleItem);
		assertThat(photoIn(afterAuto, photoId).get("matchStatus").stringValue()).isEqualTo("MANUAL");
	}

	@Test
	@DisplayName("D1 AUTO 로 매칭된 사진도 수동 매칭으로 바꿀 수 있다(→ MANUAL)")
	void manualOverridesAuto() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);
		long autoItem = standardItem(journeyId, 1, LAT);
		long chosen = standardItem(journeyId, 2, LAT);
		long photoId = insertPhoto(journeyId, at(10, 30), LAT, LNG, "auto", autoItem, null);

		JsonNode data = ApiJson.successData(putMatchItem(owner.token(), photoId, chosen), 200);

		assertThat(data.get("matchStatus").stringValue()).isEqualTo("MANUAL");
		assertThat(((Number) photoRow(photoId).get("journey_item_id")).longValue()).isEqualTo(chosen);
	}

	@Test
	@DisplayName("D2 다른 Journey(본인 소유 포함)의 항목·없는 항목 → 404 JOURNEY_ITEM_NOT_FOUND, 사진 그대로")
	void foreignOrMissingItemIsNotFound() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);
		standardItem(journeyId, 1, LAT);
		UUID otherJourney = newJourney(owner);
		long foreignItem = standardItem(otherJourney, 1, LAT);
		long photoId = insertUnmatched(journeyId, at(10, 30), LAT, LNG);
		Map<String, Object> before = photoRow(photoId);

		MvcResult foreign = putMatchItem(owner.token(), photoId, foreignItem);
		MvcResult missing = putMatchItem(owner.token(), photoId, 987_654_321_012L);

		ContractAssertions.assertContractError(foreign, ErrorCode.JOURNEY_ITEM_NOT_FOUND, "photo.match.json",
				"/responses/404/itemNotFound");
		ContractAssertions.assertContractError(missing, ErrorCode.JOURNEY_ITEM_NOT_FOUND, "photo.match.json",
				"/responses/404/itemNotFound");
		assertThat(photoRow(photoId)).isEqualTo(before);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"{\"journeyItemId\":null}", "{}"})
	@DisplayName("D3 journeyItemId null·키 없음 → 400 'journeyItemId: 필수 입력입니다.'(계약 journeyItemIdNull)")
	void requiresItemId(String body) throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);
		long photoId = insertUnmatched(journeyId, at(10, 30), LAT, LNG);

		MvcResult result = putMatch(owner.token(), Long.toString(photoId), body);

		ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, "photo.match.json",
				"/responses/400/journeyItemIdNull");
		assertThat(ApiJson.error(result, ErrorCode.INVALID_REQUEST).get("message").stringValue())
				.isEqualTo(MSG_ITEM_REQUIRED);
		assertThat(photoRow(photoId).get("match_status")).isEqualTo("unmatched");
	}

	@Test
	@DisplayName("D4 메모 교체 → 200, 응답·DB 반영. 응답 키가 계약(photo.memo.json)과 같다")
	void replacesMemo() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);
		long photoId = insertPhoto(journeyId, at(10, 30), LAT, LNG, "unmatched", null, "원래 메모");

		MvcResult result = patchPhotoMemo(owner.token(), Long.toString(photoId), "{\"memo\":\"케이블카에서 본 단풍\"}");

		JsonNode data = ApiJson.successData(result, 200);
		assertThat(data.get("memo").stringValue()).isEqualTo("케이블카에서 본 단풍");
		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.contractKeys("photo.memo.json", "/responses/200/data"));
		assertThat(photoRow(photoId).get("memo")).isEqualTo("케이블카에서 본 단풍");
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"{\"memo\":null}", "{}"})
	@DisplayName("D4 memo null·키 없음 → 메모를 지운다(200, memo=null, DB NULL)")
	void clearsMemo(String body) throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);
		long photoId = insertPhoto(journeyId, at(10, 30), LAT, LNG, "unmatched", null, "원래 메모");

		JsonNode data = ApiJson.successData(patchPhotoMemo(owner.token(), Long.toString(photoId), body), 200);

		assertThat(data.get("memo").isNull()).isTrue();
		assertThat(photoRow(photoId).get("memo")).isNull();
	}

	@Test
	@DisplayName("D5 memo 256자 → 400 'memo: 메모는 255자 이하여야 합니다.'(계약 tooLong), DB 그대로")
	void rejectsLongMemo() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);
		long photoId = insertPhoto(journeyId, at(10, 30), LAT, LNG, "unmatched", null, "원래 메모");

		MvcResult result = patchPhotoMemo(owner.token(), Long.toString(photoId),
				"{\"memo\":\"" + "가".repeat(256) + "\"}");

		ContractAssertions.assertContractError(result, ErrorCode.INVALID_REQUEST, "photo.memo.json",
				"/responses/400/tooLong");
		assertThat(ApiJson.error(result, ErrorCode.INVALID_REQUEST).get("message").stringValue())
				.isEqualTo(MSG_MEMO_TOO_LONG);
		assertThat(photoRow(photoId).get("memo")).isEqualTo("원래 메모");
	}
}
