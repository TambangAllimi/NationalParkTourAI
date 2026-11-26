package com.npjourney.record.integration;

import static com.npjourney.record.support.StoryFixtures.DIARY;
import static com.npjourney.record.support.StoryFixtures.TRIP_MEMO;
import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import java.time.OffsetDateTime;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/** STY-02~05 조회·본문 수정·평가·일기(AC-ST-G1~G10). 여행기 행은 JDBC 로 직접 넣는다. */
@DisplayName("STY-02~05 여행기 조회·수정·평가·일기 (통합: Testcontainers PostgreSQL)")
class StoryCrudIntegrationTest extends StoryIntegrationSupport {

	private static final String AI_CONTENT = "AI 가 쓴 여행기 본문이다.\n\n둘째 문단이다.";
	private static final String BLANK_CONTENT_MESSAGE = "content: 본문을 입력해 주세요.";
	private static final String LONG_CONTENT_MESSAGE = "content: 본문은 10000자 이하여야 합니다.";
	private static final String RATING_MESSAGE = "rating: 1에서 5 사이여야 합니다.";
	private static final String LONG_DIARY_MESSAGE = "diaryContent: 일기는 10000자 이하여야 합니다.";

	/** 새 소유자와 그 사용자의 빈 Journey(항목·메모 없음). */
	private record Owned(Caller owner, UUID journeyId) {
	}

	private Owned ownedJourney() throws Exception {
		Caller owner = newGuest();
		return new Owned(owner, insertJourneyWithItems(owner.userId(), TRIP_MEMO));
	}

	private static OffsetDateTime instantOf(JsonNode data, String key) {
		return OffsetDateTime.parse(data.get(key).stringValue());
	}

	private static void assertErrorMessage(MvcResult result, ErrorCode code, String message) {
		assertThat(ApiJson.error(result, code).get("message").stringValue()).isEqualTo(message);
	}

	// ---- G1·G2 조회

	@Test
	@DisplayName("AC-ST-G1 본문·일기·평가가 있는 여행기 → 200, 8키, 값 일치, 시각 +09:00")
	void getsStory() throws Exception {
		Owned owned = ownedJourney();
		long storyId = insertStory(owned.journeyId(), AI_CONTENT, DIARY, 4, true);

		JsonNode data = ApiJson.successData(getStory(owned.owner().token(), owned.journeyId()), 200);

		assertThat(ApiJson.keys(data)).containsExactlyInAnyOrder("storyId", "journeyId", "content", "diaryContent",
				"rating", "reuseIntent", "createdAt", "updatedAt");
		assertThat(data.get("storyId").longValue()).isEqualTo(storyId);
		assertThat(data.get("journeyId").stringValue()).isEqualTo(owned.journeyId().toString());
		assertThat(data.get("content").stringValue()).isEqualTo(AI_CONTENT);
		assertThat(data.get("diaryContent").stringValue()).isEqualTo(DIARY);
		assertThat(data.get("rating").intValue()).isEqualTo(4);
		assertThat(data.get("reuseIntent").booleanValue()).isTrue();
		assertSeoulOffset(data.get("createdAt").stringValue());
		assertSeoulOffset(data.get("updatedAt").stringValue());
		assertThat(instantOf(data, "createdAt")).isAtSameInstantAs(SEEDED_AT);
		assertThat(instantOf(data, "updatedAt")).isAtSameInstantAs(SEEDED_AT);
	}

	@Test
	@DisplayName("AC-ST-G2 행 없음 → 404 TRAVEL_STORY_NOT_FOUND \"여행기를 찾을 수 없습니다.\"")
	void getWithoutStoryIsNotFound() throws Exception {
		Owned owned = ownedJourney();

		assertErrorMessage(getStory(owned.owner().token(), owned.journeyId()), ErrorCode.TRAVEL_STORY_NOT_FOUND,
				"여행기를 찾을 수 없습니다.");
	}

	@Test
	@DisplayName("AC-ST-G2 빈 행(일기 저장 후 diaryContent:null 로 지움, 본문 없음) → 404 TRAVEL_STORY_NOT_FOUND")
	void getEmptyRowIsNotFound() throws Exception {
		Owned owned = ownedJourney();
		ApiJson.successData(putDiary(owned.owner().token(), owned.journeyId(), jsonBody("diaryContent", "잠깐 쓴 일기")),
				200);
		ApiJson.successData(putDiary(owned.owner().token(), owned.journeyId(), jsonBody("diaryContent", null)), 200);

		ApiJson.error(getStory(owned.owner().token(), owned.journeyId()), ErrorCode.TRAVEL_STORY_NOT_FOUND);
		assertThat(storyCount(owned.journeyId())).isEqualTo(1);
	}

	@Test
	@DisplayName("AC-ST-G2 일기만 있음 → 200, content=null")
	void getDiaryOnly() throws Exception {
		Owned owned = ownedJourney();
		insertStory(owned.journeyId(), null, DIARY, null, null);

		JsonNode data = ApiJson.successData(getStory(owned.owner().token(), owned.journeyId()), 200);

		assertThat(data.get("content").isNull()).isTrue();
		assertThat(data.get("diaryContent").stringValue()).isEqualTo(DIARY);
	}

	// ---- G3~G5 본문 수정

	@Test
	@DisplayName("AC-ST-G3 본문 수정 → 200, content 교체(앞뒤 공백 그대로), diaryContent·rating·reuseIntent 그대로, updatedAt 증가")
	void updatesContent() throws Exception {
		Owned owned = ownedJourney();
		insertStory(owned.journeyId(), AI_CONTENT, DIARY, 3, false);
		String edited = "  내가 고친 본문이다.\n\n둘째 문단.  ";

		JsonNode data = ApiJson.successData(putContent(owned.owner().token(), owned.journeyId(),
				jsonBody("content", edited)), 200);

		assertThat(data.get("content").stringValue()).isEqualTo(edited);
		assertThat(data.get("diaryContent").stringValue()).isEqualTo(DIARY);
		assertThat(data.get("rating").intValue()).isEqualTo(3);
		assertThat(data.get("reuseIntent").booleanValue()).isFalse();
		assertThat(instantOf(data, "updatedAt")).isAfter(SEEDED_AT);
		assertThat(storyRow(owned.journeyId()).get("content")).isEqualTo(edited);
	}

	@ParameterizedTest(name = "AC-ST-G4 본문 {0} → 400 \"content: 본문을 입력해 주세요.\"")
	@ValueSource(strings = {"{\"content\":\"\"}", "{\"content\":\"   \"}", "{}"})
	void blankContentIsRejected(String body) throws Exception {
		Owned owned = ownedJourney();
		insertStory(owned.journeyId(), AI_CONTENT, null, null, null);

		assertErrorMessage(putContent(owned.owner().token(), owned.journeyId(), body), ErrorCode.INVALID_REQUEST,
				BLANK_CONTENT_MESSAGE);
		assertThat(storyRow(owned.journeyId()).get("content")).isEqualTo(AI_CONTENT);
	}

	@Test
	@DisplayName("AC-ST-G4 10001자 → 400 \"content: 본문은 10000자 이하여야 합니다.\", 10000자 → 200")
	void contentLengthLimit() throws Exception {
		Owned owned = ownedJourney();
		insertStory(owned.journeyId(), AI_CONTENT, null, null, null);

		assertErrorMessage(putContent(owned.owner().token(), owned.journeyId(), jsonBody("content", "가".repeat(10001))),
				ErrorCode.INVALID_REQUEST, LONG_CONTENT_MESSAGE);
		JsonNode data = ApiJson.successData(putContent(owned.owner().token(), owned.journeyId(),
				jsonBody("content", "가".repeat(10000))), 200);
		assertThat(data.get("content").stringValue()).hasSize(10000);
	}

	@Test
	@DisplayName("AC-ST-G5 행 없음 → 404 TRAVEL_STORY_NOT_FOUND, 행이 생기지 않는다")
	void updateWithoutStoryIsNotFound() throws Exception {
		Owned owned = ownedJourney();

		ApiJson.error(putContent(owned.owner().token(), owned.journeyId(), jsonBody("content", "본문")),
				ErrorCode.TRAVEL_STORY_NOT_FOUND);
		assertThat(storyCount(owned.journeyId())).isZero();
	}

	@Test
	@DisplayName("AC-ST-G5 일기만 있음 → 404 TRAVEL_STORY_NOT_FOUND, content 는 NULL 그대로")
	void updateDiaryOnlyIsNotFound() throws Exception {
		Owned owned = ownedJourney();
		insertStory(owned.journeyId(), null, DIARY, null, null);

		ApiJson.error(putContent(owned.owner().token(), owned.journeyId(), jsonBody("content", "본문")),
				ErrorCode.TRAVEL_STORY_NOT_FOUND);
		assertThat(storyRow(owned.journeyId()).get("content")).isNull();
		assertThat(storyCount(owned.journeyId())).isEqualTo(1);
	}

	// ---- G6~G8 평가

	@Test
	@DisplayName("AC-ST-G6 {rating:5,reuseIntent:true} → 반영, 이어서 {rating:null,reuseIntent:false} → rating=null, {} → 둘 다 null, 본문·일기 그대로")
	void ratesStory() throws Exception {
		Owned owned = ownedJourney();
		insertStory(owned.journeyId(), AI_CONTENT, DIARY, null, null);
		String token = owned.owner().token();

		JsonNode first = ApiJson.successData(putRating(token, owned.journeyId(), "{\"rating\":5,\"reuseIntent\":true}"),
				200);
		assertThat(first.get("rating").intValue()).isEqualTo(5);
		assertThat(first.get("reuseIntent").booleanValue()).isTrue();
		assertThat(first.get("content").stringValue()).isEqualTo(AI_CONTENT);
		assertThat(first.get("diaryContent").stringValue()).isEqualTo(DIARY);

		JsonNode second = ApiJson.successData(putRating(token, owned.journeyId(),
				"{\"rating\":null,\"reuseIntent\":false}"), 200);
		assertThat(second.get("rating").isNull()).isTrue();
		assertThat(second.get("reuseIntent").booleanValue()).isFalse();

		JsonNode third = ApiJson.successData(putRating(token, owned.journeyId(), "{}"), 200);
		assertThat(third.get("rating").isNull()).isTrue();
		assertThat(third.get("reuseIntent").isNull()).isTrue();
		assertThat(storyRow(owned.journeyId()).get("rating")).isNull();
	}

	@Test
	@DisplayName("AC-ST-G6 일기만 있는 여행기도 평가할 수 있다(200)")
	void ratesDiaryOnlyStory() throws Exception {
		Owned owned = ownedJourney();
		insertStory(owned.journeyId(), null, DIARY, null, null);

		JsonNode data = ApiJson.successData(putRating(owned.owner().token(), owned.journeyId(), "{\"rating\":4}"), 200);

		assertThat(data.get("rating").intValue()).isEqualTo(4);
		assertThat(data.get("content").isNull()).isTrue();
	}

	@ParameterizedTest(name = "AC-ST-G7 rating {0} → 400 \"rating: 1에서 5 사이여야 합니다.\"")
	@ValueSource(ints = {0, 6})
	void ratingOutOfRange(int rating) throws Exception {
		Owned owned = ownedJourney();
		insertStory(owned.journeyId(), AI_CONTENT, null, null, null);

		assertErrorMessage(putRating(owned.owner().token(), owned.journeyId(), "{\"rating\":" + rating + "}"),
				ErrorCode.INVALID_REQUEST, RATING_MESSAGE);
	}

	@Test
	@DisplayName("AC-ST-G7 rating \"five\" → 400 INVALID_REQUEST")
	void ratingNotNumber() throws Exception {
		Owned owned = ownedJourney();
		insertStory(owned.journeyId(), AI_CONTENT, null, null, null);

		ApiJson.error(putRating(owned.owner().token(), owned.journeyId(), "{\"rating\":\"five\"}"),
				ErrorCode.INVALID_REQUEST);
	}

	@ParameterizedTest(name = "AC-ST-G7 rating {0} → 200")
	@ValueSource(ints = {1, 5})
	void ratingBoundaries(int rating) throws Exception {
		Owned owned = ownedJourney();
		insertStory(owned.journeyId(), AI_CONTENT, null, null, null);

		JsonNode data = ApiJson.successData(putRating(owned.owner().token(), owned.journeyId(),
				"{\"rating\":" + rating + "}"), 200);

		assertThat(data.get("rating").intValue()).isEqualTo(rating);
	}

	@Test
	@DisplayName("AC-ST-G8 행 없음 → 404 TRAVEL_STORY_NOT_FOUND")
	void rateWithoutStoryIsNotFound() throws Exception {
		Owned owned = ownedJourney();

		ApiJson.error(putRating(owned.owner().token(), owned.journeyId(), "{\"rating\":5}"),
				ErrorCode.TRAVEL_STORY_NOT_FOUND);
		assertThat(storyCount(owned.journeyId())).isZero();
	}

	@Test
	@DisplayName("AC-ST-G8 빈 행 → 404 TRAVEL_STORY_NOT_FOUND")
	void rateEmptyRowIsNotFound() throws Exception {
		Owned owned = ownedJourney();
		insertStory(owned.journeyId(), null, null, null, null);

		ApiJson.error(putRating(owned.owner().token(), owned.journeyId(), "{\"rating\":5}"),
				ErrorCode.TRAVEL_STORY_NOT_FOUND);
		assertThat(storyRow(owned.journeyId()).get("rating")).isNull();
	}

	// ---- G9 일기

	@Test
	@DisplayName("AC-ST-G9 행 없음 → 200, content=null, 새 storyId, 행 +1")
	void diaryCreatesRow() throws Exception {
		Owned owned = ownedJourney();

		JsonNode data = ApiJson.successData(putDiary(owned.owner().token(), owned.journeyId(),
				jsonBody("diaryContent", DIARY)), 200);

		assertThat(data.get("storyId").isNumber()).isTrue();
		assertThat(data.get("content").isNull()).isTrue();
		assertThat(data.get("diaryContent").stringValue()).isEqualTo(DIARY);
		assertThat(storyCount(owned.journeyId())).isEqualTo(1);
		assertThat(storyRow(owned.journeyId()).get("story_id")).isEqualTo(data.get("storyId").longValue());
	}

	@Test
	@DisplayName("AC-ST-G9 본문·평가가 있는 행 → diaryContent 만 바뀐다")
	void diaryChangesOnlyDiary() throws Exception {
		Owned owned = ownedJourney();
		long storyId = insertStory(owned.journeyId(), AI_CONTENT, null, 5, true);

		JsonNode data = ApiJson.successData(putDiary(owned.owner().token(), owned.journeyId(),
				jsonBody("diaryContent", "새 일기\n둘째 줄")), 200);

		assertThat(data.get("storyId").longValue()).isEqualTo(storyId);
		assertThat(data.get("diaryContent").stringValue()).isEqualTo("새 일기\n둘째 줄");
		assertThat(data.get("content").stringValue()).isEqualTo(AI_CONTENT);
		assertThat(data.get("rating").intValue()).isEqualTo(5);
		assertThat(data.get("reuseIntent").booleanValue()).isTrue();
	}

	@ParameterizedTest(name = "AC-ST-G9 {0} → 일기 NULL, 본문 유지")
	@ValueSource(strings = {"{\"diaryContent\":null}", "{}"})
	void diaryCleared(String body) throws Exception {
		Owned owned = ownedJourney();
		insertStory(owned.journeyId(), AI_CONTENT, DIARY, null, null);

		JsonNode data = ApiJson.successData(putDiary(owned.owner().token(), owned.journeyId(), body), 200);

		assertThat(data.get("diaryContent").isNull()).isTrue();
		assertThat(data.get("content").stringValue()).isEqualTo(AI_CONTENT);
		assertThat(storyRow(owned.journeyId()).get("diary_content")).isNull();
	}

	@Test
	@DisplayName("AC-ST-G9 10001자 → 400 \"diaryContent: 일기는 10000자 이하여야 합니다.\", 10000자 → 200, TRAVEL_STORY_NOT_FOUND 는 나지 않는다")
	void diaryLengthLimit() throws Exception {
		Owned owned = ownedJourney();

		assertErrorMessage(putDiary(owned.owner().token(), owned.journeyId(), jsonBody("diaryContent",
				"가".repeat(10001))), ErrorCode.INVALID_REQUEST, LONG_DIARY_MESSAGE);
		assertThat(storyCount(owned.journeyId())).isZero();
		JsonNode data = ApiJson.successData(putDiary(owned.owner().token(), owned.journeyId(),
				jsonBody("diaryContent", "가".repeat(10000))), 200);
		assertThat(data.get("diaryContent").stringValue()).hasSize(10000);
	}

	// ---- G10

	@Test
	@DisplayName("AC-ST-G10 소유자 토큰으로 GET …/story/context → 404 RESOURCE_NOT_FOUND(엔드포인트 제거, ADR-0309)")
	void contextEndpointIsRemoved() throws Exception {
		Owned owned = ownedJourney();
		insertStory(owned.journeyId(), null, DIARY, null, null);

		MvcResult result = mockMvc.perform(withToken(get(storyPath(owned.journeyId()) + "/context"),
				owned.owner().token())).andReturn();

		ApiJson.error(result, ErrorCode.RESOURCE_NOT_FOUND);
	}
}
