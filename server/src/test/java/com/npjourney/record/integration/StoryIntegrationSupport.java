package com.npjourney.record.integration;

import static com.npjourney.record.support.StoryFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;

import com.npjourney.journey.integration.JourneyDbFixtures;
import com.npjourney.journey.integration.JourneyDbFixtures.ItemSpec;
import com.npjourney.journey.integration.JourneyDbFixtures.JourneySpec;
import com.npjourney.record.dto.VisitLogDto;
import com.npjourney.record.dto.VisitLogItemDto;
import com.npjourney.session.integration.SessionIntegrationTestSupport;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import tools.jackson.databind.json.JsonMapper;

/**
 * 여행기 STY-01~05 통합 테스트 공통 설정(Handoff 6.0). SessionIntegrationTestSupport 의 Testcontainers PostgreSQL·실제
 * Security·fake 프로필에 {@code @Primary} {@link ScriptableStoryGeneration} 을 더한다. Journey·항목은
 * {@link JourneyDbFixtures}, 사진·여행기는 JDBC 로 직접 넣어 다른 API 결함이 번지지 않게 한다.
 * 모든 테스트가 새 사용자·새 Journey 를 쓰므로 행 정리는 하지 않고 Journey 단위로 센다.
 */
@Import(StoryIntegrationSupport.StoryStubConfig.class)
public abstract class StoryIntegrationSupport extends SessionIntegrationTestSupport {

	/** 과거 시각(UTC): 직접 넣은 travel_story 행의 created_at·updated_at(수정 후 updatedAt 증가 확인용으로 now() 보다 앞선다). */
	protected static final OffsetDateTime SEEDED_AT = OffsetDateTime.of(2026, 1, 2, 3, 0, 0, 0, ZoneOffset.UTC);

	private static final JsonMapper JSON = JsonMapper.builder().build();

	@TestConfiguration(proxyBeanMethods = false)
	static class StoryStubConfig {

		@Bean
		@Primary
		ScriptableStoryGeneration scriptableStoryGeneration() {
			return new ScriptableStoryGeneration();
		}
	}

	@Autowired
	protected ScriptableStoryGeneration storyGeneration;

	protected JourneyDbFixtures fixtures;

	@BeforeEach
	void resetStoryStub() {
		storyGeneration.reset();
		fixtures = new JourneyDbFixtures(jdbc);
	}

	@AfterEach
	void resetStoryStubAfterTest() {
		storyGeneration.reset();
	}

	// ---- 픽스처 ----

	/** NAEJANG Journey 의 id 와 항목 id(seq 1~5). */
	protected record Naejang(UUID journeyId, List<Long> itemIds) {

		long itemId(int seqNo) {
			return itemIds.get(seqNo - 1);
		}
	}

	protected static ItemSpec itemSpec(int seqNo, String name, String categoryLabel, OffsetDateTime arrivalOrNull,
			boolean completed, boolean last) {
		return new ItemSpec(seqNo, "local_poi", 900_100L + seqNo, name, 35.49 + seqNo * 0.001, 126.89, categoryLabel,
				arrivalOrNull, arrivalOrNull == null ? null : arrivalOrNull.plusMinutes(30), 30, last ? null : 10, false,
				completed, null, "PLAN_B_공공", null);
	}

	/** NAEJANG(Handoff 6.0): 항목 5개 + 여행 메모(memoOrNull) + 사진 5장(UNMATCHED 포함, withPhotos 일 때). */
	protected Naejang insertNaejang(String ownerUserIdOrNull, String memoOrNull, boolean withPhotos) {
		UUID journeyId = fixtures.insertJourney(JourneySpec.of(ownerUserIdOrNull).withTitle(JOURNEY_TITLE)
				.withMemo(memoOrNull));
		List<Long> itemIds = new ArrayList<>();
		itemIds.add(fixtures.insertItem(journeyId, itemSpec(1, TRAIL, "탐방", ARRIVAL_1, true, false)));
		itemIds.add(fixtures.insertItem(journeyId, itemSpec(2, RESTAURANT, "식음", ARRIVAL_2, true, false)));
		itemIds.add(fixtures.insertItem(journeyId, itemSpec(3, CABLE_CAR, "체험", ARRIVAL_3, false, false)));
		itemIds.add(fixtures.insertItem(journeyId, itemSpec(4, TEA_HOUSE, "식음", ARRIVAL_4, false, false)));
		itemIds.add(fixtures.insertItem(journeyId, itemSpec(5, MARKET, "상권", ARRIVAL_5, true, true)));
		if (withPhotos) {
			insertPhoto(journeyId, itemIds.get(0), "auto", TAKEN_11, MEMO_LEAVES);
			insertPhoto(journeyId, itemIds.get(0), "auto", TAKEN_12, MEMO_PARENTS);
			insertPhoto(journeyId, itemIds.get(1), "manual", TAKEN_13, MEMO_BIBIMBAP);
			insertPhoto(journeyId, itemIds.get(3), "manual", TAKEN_14, null);
			insertPhoto(journeyId, null, "unmatched", TAKEN_15, MEMO_UNMATCHED);
		}
		return new Naejang(journeyId, List.copyOf(itemIds));
	}

	/** 항목만 있는 Journey(메모 없음). completed 는 항목별 완료 여부. */
	protected UUID insertJourneyWithItems(String ownerUserIdOrNull, String memoOrNull, boolean... completed) {
		UUID journeyId = fixtures.insertJourney(JourneySpec.of(ownerUserIdOrNull).withMemo(memoOrNull));
		for (int k = 0; k < completed.length; k++) {
			int seqNo = k + 1;
			fixtures.insertItem(journeyId, itemSpec(seqNo, "장소-" + seqNo, "관광", at("09:00").plusHours(k),
					completed[k], seqNo == completed.length));
		}
		return journeyId;
	}

	protected void insertPhoto(UUID journeyId, Long itemIdOrNull, String matchStatus, OffsetDateTime takenAtOrNull,
			String memoOrNull) {
		jdbc.update("""
				insert into photo (journey_id, journey_item_id, file_url, taken_at, match_status, memo)
				values (cast(? as uuid), ?, ?, cast(? as timestamptz), ?, ?)
				""", journeyId.toString(), itemIdOrNull, "https://files.example/" + UUID.randomUUID() + ".jpg",
				timestamp(takenAtOrNull), matchStatus, memoOrNull);
	}

	/** travel_story 행을 직접 넣는다(시각은 SEEDED_AT). story_id 를 돌려준다. */
	protected long insertStory(UUID journeyId, String contentOrNull, String diaryOrNull, Integer ratingOrNull,
			Boolean reuseOrNull) {
		jdbc.update("""
				insert into travel_story (journey_id, content, diary_content, rating, reuse_intent, created_at, updated_at)
				values (cast(? as uuid), ?, ?, ?, ?, cast(? as timestamptz), cast(? as timestamptz))
				""", journeyId.toString(), contentOrNull, diaryOrNull, ratingOrNull, reuseOrNull, timestamp(SEEDED_AT),
				timestamp(SEEDED_AT));
		Long storyId = jdbc.queryForObject("select story_id from travel_story where journey_id = cast(? as uuid)",
				Long.class, journeyId.toString());
		return storyId == null ? -1L : storyId;
	}

	private static String timestamp(OffsetDateTime valueOrNull) {
		return valueOrNull == null ? null : DateTimeFormatter.ISO_OFFSET_DATE_TIME.format(valueOrNull);
	}

	protected int storyCount(UUID journeyId) {
		Integer count = jdbc.queryForObject("select count(*) from travel_story where journey_id = cast(? as uuid)",
				Integer.class, journeyId.toString());
		return count == null ? 0 : count;
	}

	/** travel_story 한 행(없으면 null). */
	protected Map<String, Object> storyRow(UUID journeyId) {
		List<Map<String, Object>> rows = jdbc.queryForList(
				"select * from travel_story where journey_id = cast(? as uuid)", journeyId.toString());
		return rows.isEmpty() ? null : rows.get(0);
	}

	// ---- 호출 ----

	protected String storyPath(Object journeyId) {
		return JOURNEYS_URL + "/" + journeyId + "/story";
	}

	protected MvcResult postStory(String tokenOrNull, Object journeyId) throws Exception {
		return mockMvc.perform(withToken(post(storyPath(journeyId)), tokenOrNull)).andReturn();
	}

	protected MvcResult getStory(String tokenOrNull, Object journeyId) throws Exception {
		return mockMvc.perform(withToken(get(storyPath(journeyId)), tokenOrNull)).andReturn();
	}

	protected MvcResult putJson(String tokenOrNull, String path, String body) throws Exception {
		MockHttpServletRequestBuilder request = withToken(put(path), tokenOrNull)
				.contentType(MediaType.APPLICATION_JSON).content(body);
		return mockMvc.perform(request).andReturn();
	}

	protected MvcResult putContent(String tokenOrNull, Object journeyId, String body) throws Exception {
		return putJson(tokenOrNull, storyPath(journeyId), body);
	}

	protected MvcResult putRating(String tokenOrNull, Object journeyId, String body) throws Exception {
		return putJson(tokenOrNull, storyPath(journeyId) + "/rating", body);
	}

	protected MvcResult putDiary(String tokenOrNull, Object journeyId, String body) throws Exception {
		return putJson(tokenOrNull, storyPath(journeyId) + "/diary", body);
	}

	/** {"key": value}(value 가 null 이면 JSON null). 문자열은 JSON 이스케이프된다. */
	protected static String jsonBody(String key, Object valueOrNull) {
		Map<String, Object> body = new LinkedHashMap<>();
		body.put(key, valueOrNull);
		return JSON.writeValueAsString(body);
	}

	// ---- 단언 ----

	/** 방문 기록이 기대와 같다. 시각은 같은 순간인지로 비교한다(DB 에서 읽은 오프셋은 드라이버 설정에 따른다). */
	protected static void assertSameVisitLog(VisitLogDto actual, VisitLogDto expected) {
		assertThat(actual.items()).hasSameSizeAs(expected.items());
		for (int k = 0; k < expected.items().size(); k++) {
			VisitLogItemDto actualItem = actual.items().get(k);
			VisitLogItemDto expectedItem = expected.items().get(k);
			assertThat(actualItem.placeName()).as("items[%d].placeName", k).isEqualTo(expectedItem.placeName());
			assertThat(actualItem.photoCount()).as("items[%d].photoCount", k).isEqualTo(expectedItem.photoCount());
			assertThat(actualItem.memos()).as("items[%d].memos", k).isEqualTo(expectedItem.memos());
			if (expectedItem.visitedAt() == null) {
				assertThat(actualItem.visitedAt()).as("items[%d].visitedAt", k).isNull();
			}
			else {
				assertThat(actualItem.visitedAt()).as("items[%d].visitedAt", k)
						.isAtSameInstantAs(expectedItem.visitedAt());
			}
		}
		assertThat(actual.tripMemo()).isEqualTo(expected.tripMemo());
		assertThat(actual.diary()).isEqualTo(expected.diary());
	}

	/** 응답 시각 문자열이 +09:00 오프셋이다. */
	protected static void assertSeoulOffset(String isoText) {
		assertThat(isoText).as("응답 시각 %s", isoText).endsWith("+09:00");
	}
}
