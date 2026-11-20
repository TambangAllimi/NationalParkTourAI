package com.npjourney.record.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/** PHO-05 사진 목록 조회(L1~L5). 읽기 전용: 매칭 상태·메모를 바꾸지 않는다. 사진 행은 JdbcTemplate 으로 넣는다. */
@DisplayName("PHO-05 사진 목록 조회 (통합: L1~L5)")
class PhotoListIntegrationTest extends PhotoIntegrationSupport {

	private static final double LAT = 35.4900;
	private static final double LNG = 126.8800;

	private MvcResult list(String tokenOrNull, String journeyId) throws Exception {
		return mockMvc.perform(withToken(get(JOURNEYS_URL + "/" + journeyId + "/photos"), tokenOrNull)).andReturn();
	}

	private static List<Long> photoIds(JsonNode list) {
		List<Long> ids = new ArrayList<>();
		list.forEach(photo -> ids.add(photo.get("photoId").longValue()));
		return ids;
	}

	@Test
	@DisplayName("L1 이 Journey 의 사진 전체를 PHO-02 와 같은 순서로 돌려주고, 원소 키가 계약(photo.list.json)과 같다")
	void listsAllPhotosInResponseOrder() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);
		long itemId = insertItem(journeyId, 1, CATEGORY_SIGHTSEEING, LAT, LNG, at(10, 0), at(11, 0));
		long noon = insertUnmatched(journeyId, at(12, 0), null, null);
		long noTime = insertUnmatched(journeyId, null, null, null);
		long manual = insertPhoto(journeyId, at(9, 0), null, null, "manual", itemId, "메모");
		UUID otherJourney = newJourney(owner);
		insertUnmatched(otherJourney, at(8, 0), null, null);

		JsonNode data = ApiJson.successData(list(owner.token(), journeyId.toString()), 200);

		assertThat(photoIds(data)).containsExactly(manual, noon, noTime);
		JsonNode first = data.get(0);
		assertThat(first.get("matchStatus").stringValue()).isEqualTo("MANUAL");
		assertThat(first.get("journeyItemId").longValue()).isEqualTo(itemId);
		assertThat(first.get("memo").stringValue()).isEqualTo("메모");
		assertThat(ApiJson.keys(first))
				.isEqualTo(ApiJson.contractKeys("photo.list.json", "/responses/200/data/0"));
	}

	@Test
	@DisplayName("L2 조회는 자동 매칭을 하지 않는다: 규칙에 맞는 UNMATCHED 사진도 그대로 UNMATCHED")
	void doesNotAutoMatch() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);
		insertItem(journeyId, 1, CATEGORY_SIGHTSEEING, LAT, LNG, at(10, 0), at(11, 0));
		long photoId = insertUnmatched(journeyId, at(10, 30), LAT, LNG);

		JsonNode data = ApiJson.successData(list(owner.token(), journeyId.toString()), 200);

		assertThat(data.get(0).get("matchStatus").stringValue()).isEqualTo("UNMATCHED");
		assertThat(photoRow(photoId).get("match_status")).isEqualTo("unmatched");
		assertThat(photoRow(photoId).get("journey_item_id")).isNull();
	}

	@Test
	@DisplayName("L3 사진이 없으면 data=[]")
	void emptyList() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);

		JsonNode data = ApiJson.successData(list(owner.token(), journeyId.toString()), 200);

		assertThat(data.isArray()).isTrue();
		assertThat(data.size()).isZero();
	}

	@Test
	@DisplayName("L4 남의 Journey 는 403, 없는 Journey 는 404")
	void ownership() throws Exception {
		Caller owner = newGuest();
		Caller stranger = newGuest();
		UUID journeyId = newJourney(owner);
		insertUnmatched(journeyId, at(10, 0), null, null);

		ApiJson.errorWithDefaultMessage(list(stranger.token(), journeyId.toString()), ErrorCode.FORBIDDEN);
		ApiJson.errorWithDefaultMessage(list(owner.token(), UUID.randomUUID().toString()), ErrorCode.JOURNEY_NOT_FOUND);
	}

	@Test
	@DisplayName("L5 토큰이 없으면 401")
	void requiresToken() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = newJourney(owner);

		ApiJson.errorWithDefaultMessage(list(null, journeyId.toString()), ErrorCode.UNAUTHORIZED);
	}
}
