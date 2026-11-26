package com.npjourney.record.integration;

import static com.npjourney.record.support.StoryFixtures.*;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.record.dto.VisitLogDto;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/** STY-01 AI 여행기 생성(AC-ST-F1~F9). 실제 PostgreSQL·Security, Step F 는 스크립트 스텁. */
@DisplayName("STY-01 여행기 생성 (통합: Testcontainers PostgreSQL)")
class StoryCreateIntegrationTest extends StoryIntegrationSupport {

	private static final Duration ENTER_WAIT = Duration.ofSeconds(10);
	private static final long RESPONSE_WAIT_SECONDS = 20;
	private static final String NO_RECORDS_MESSAGE =
			"여행 기록(매칭된 사진·완료한 장소·메모·일기)이 없어 여행기를 만들 수 없습니다.";

	private final ExecutorService executor = Executors.newFixedThreadPool(2);

	@AfterEach
	void stopExecutor() {
		storyGeneration.reset();
		executor.shutdownNow();
	}

	private Future<MvcResult> postStoryAsync(String token, UUID journeyId) {
		Callable<MvcResult> call = () -> postStory(token, journeyId);
		return executor.submit(call);
	}

	private static MvcResult await(Future<MvcResult> future) throws Exception {
		return future.get(RESPONSE_WAIT_SECONDS, TimeUnit.SECONDS);
	}

	private void assertStubEntered(int calls) throws InterruptedException {
		assertThat(storyGeneration.awaitCalls(calls, ENTER_WAIT)).as("Step F 스텁 진입 %d건", calls).isTrue();
	}

	// ---- F1

	@Test
	@DisplayName("AC-ST-F1 NAEJANG(일기 없음, 여행 메모 있음) → 201, data 8키, content=스텁 문구, 나머지 null, 시각 +09:00, 행 +1, 스텁 입력=NAEJANG_LOG(일기 null)·트랜잭션 밖")
	void createsStory() throws Exception {
		Caller owner = newGuest();
		Naejang naejang = insertNaejang(owner.userId(), TRIP_MEMO, true);

		JsonNode data = ApiJson.successData(postStory(owner.token(), naejang.journeyId()), 201);

		assertThat(ApiJson.keys(data)).containsExactlyInAnyOrder("storyId", "journeyId", "content", "diaryContent",
				"rating", "reuseIntent", "createdAt", "updatedAt");
		assertThat(data.get("storyId").isNumber()).isTrue();
		assertThat(data.get("journeyId").stringValue()).isEqualTo(naejang.journeyId().toString());
		assertThat(data.get("content").stringValue()).isEqualTo(ScriptableStoryGeneration.DEFAULT_STORY);
		assertThat(data.get("diaryContent").isNull()).isTrue();
		assertThat(data.get("rating").isNull()).isTrue();
		assertThat(data.get("reuseIntent").isNull()).isTrue();
		assertSeoulOffset(data.get("createdAt").stringValue());
		assertSeoulOffset(data.get("updatedAt").stringValue());
		assertThat(storyCount(naejang.journeyId())).isEqualTo(1);
		assertThat(storyRow(naejang.journeyId()).get("content")).isEqualTo(ScriptableStoryGeneration.DEFAULT_STORY);

		assertThat(storyGeneration.calls()).singleElement().satisfies(call -> {
			assertSameVisitLog(call.visitLog(), withDiary(NAEJANG_LOG, null));
			assertThat(call.transactionActive()).as("LLM 호출은 트랜잭션 밖").isFalse();
		});
	}

	// ---- F2

	@Test
	@DisplayName("AC-ST-F2 STY-05 로 일기 저장 후 STY-01 → 201, 같은 storyId 에 content 채움, diaryContent 유지, 행 수 그대로, 스텁 입력 diary=저장한 일기")
	void fillsDiaryOnlyStory() throws Exception {
		Caller owner = newGuest();
		Naejang naejang = insertNaejang(owner.userId(), TRIP_MEMO, true);
		JsonNode diary = ApiJson.successData(putDiary(owner.token(), naejang.journeyId(),
				jsonBody("diaryContent", DIARY)), 200);

		JsonNode data = ApiJson.successData(postStory(owner.token(), naejang.journeyId()), 201);

		assertThat(data.get("storyId").longValue()).isEqualTo(diary.get("storyId").longValue());
		assertThat(data.get("content").stringValue()).isEqualTo(ScriptableStoryGeneration.DEFAULT_STORY);
		assertThat(data.get("diaryContent").stringValue()).isEqualTo(DIARY);
		assertThat(storyCount(naejang.journeyId())).isEqualTo(1);
		assertThat(storyGeneration.calls()).singleElement()
				.satisfies(call -> assertThat(call.visitLog().diary()).isEqualTo(DIARY));
	}

	// ---- F3

	@Test
	@DisplayName("AC-ST-F3 사진 0장·메모·일기 없음·완료 항목 2개 → 201, 스텁 입력 items 2개(photoCount=0)")
	void completedItemsOnly() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = insertJourneyWithItems(owner.userId(), null, true, false, true);

		ApiJson.successData(postStory(owner.token(), journeyId), 201);

		assertThat(storyGeneration.calls()).singleElement().satisfies(call -> {
			VisitLogDto log = call.visitLog();
			assertThat(log.items()).hasSize(2).allSatisfy(item -> {
				assertThat(item.photoCount()).isZero();
				assertThat(item.memos()).isEmpty();
			});
			assertThat(log.items()).extracting(item -> item.placeName()).containsExactly("장소-1", "장소-3");
			assertThat(log.tripMemo()).isNull();
			assertThat(log.diary()).isNull();
		});
	}

	// ---- F4

	@Test
	@DisplayName("AC-ST-F4 완료 0 + UNMATCHED 사진(메모 있음)만 + 여행 메모 공백 + 일기 없음 → 400 INVALID_REQUEST(2.2 원문), 스텁 0회, 행 변화 없음")
	void noEvidenceIsBadRequest() throws Exception {
		Caller owner = newGuest();
		UUID journeyId = insertJourneyWithItems(owner.userId(), "   ", false, false);
		insertPhoto(journeyId, null, "unmatched", at("10:00"), MEMO_UNMATCHED);

		MvcResult result = postStory(owner.token(), journeyId);

		JsonNode error = ApiJson.error(result, ErrorCode.INVALID_REQUEST);
		assertThat(error.get("message").stringValue()).isEqualTo(NO_RECORDS_MESSAGE);
		assertThat(storyGeneration.callCount()).isZero();
		assertThat(storyCount(journeyId)).isZero();
	}

	// ---- F5

	@Test
	@DisplayName("AC-ST-F5 AI 본문이 있는 Journey → 409 DUPLICATE_STORY \"이미 여행기가 있습니다.\", 스텁 0회")
	void existingStoryIsConflict() throws Exception {
		Caller owner = newGuest();
		Naejang naejang = insertNaejang(owner.userId(), TRIP_MEMO, true);
		insertStory(naejang.journeyId(), "이미 있는 본문", null, null, null);

		MvcResult result = postStory(owner.token(), naejang.journeyId());

		assertThat(ApiJson.error(result, ErrorCode.DUPLICATE_STORY).get("message").stringValue())
				.isEqualTo("이미 여행기가 있습니다.");
		assertThat(storyGeneration.callCount()).isZero();
		assertThat(storyRow(naejang.journeyId()).get("content")).isEqualTo("이미 있는 본문");
	}

	// ---- F6

	@Test
	@DisplayName("AC-ST-F6 스텁이 LLM_CALL_FAILED → 502 \"AI 호출에 실패했습니다.\", 행 없음")
	void llmFailureSavesNothing() throws Exception {
		Caller owner = newGuest();
		Naejang naejang = insertNaejang(owner.userId(), TRIP_MEMO, true);
		storyGeneration.fail(new BusinessException(ErrorCode.LLM_CALL_FAILED));

		MvcResult result = postStory(owner.token(), naejang.journeyId());

		assertThat(ApiJson.error(result, ErrorCode.LLM_CALL_FAILED).get("message").stringValue())
				.isEqualTo("AI 호출에 실패했습니다.");
		assertThat(storyCount(naejang.journeyId())).isZero();
		assertThat(storyGeneration.callCount()).isEqualTo(1);
	}

	@Test
	@DisplayName("AC-ST-F6 일기만 있던 Journey 에서 502 → 그 행의 content NULL·diary_content·updated_at 이 호출 전과 같다")
	void llmFailureKeepsDiaryRow() throws Exception {
		Caller owner = newGuest();
		Naejang naejang = insertNaejang(owner.userId(), TRIP_MEMO, true);
		insertStory(naejang.journeyId(), null, DIARY, null, null);
		Map<String, Object> before = storyRow(naejang.journeyId());
		storyGeneration.fail(new BusinessException(ErrorCode.LLM_CALL_FAILED));

		MvcResult result = postStory(owner.token(), naejang.journeyId());

		ApiJson.error(result, ErrorCode.LLM_CALL_FAILED);
		Map<String, Object> after = storyRow(naejang.journeyId());
		assertThat(after.get("content")).isNull();
		assertThat(after.get("diary_content")).isEqualTo(DIARY);
		assertThat(after.get("updated_at")).isEqualTo(before.get("updated_at"));
		assertThat(storyGeneration.calls()).singleElement()
				.satisfies(call -> assertThat(call.visitLog().diary()).isEqualTo(DIARY));
	}

	// ---- F7

	@Test
	@DisplayName("AC-ST-F7 게이트를 닫고 같은 Journey 에 POST 2건 병렬 → 둘 다 스텁 진입 후 열기 → 상태 {201, 409}, 행 1개, 스텁 2회")
	void concurrentCreatesYieldOneStory() throws Exception {
		Caller owner = newGuest();
		Naejang naejang = insertNaejang(owner.userId(), TRIP_MEMO, true);
		storyGeneration.closeGate();

		Future<MvcResult> first = postStoryAsync(owner.token(), naejang.journeyId());
		Future<MvcResult> second = postStoryAsync(owner.token(), naejang.journeyId());
		assertStubEntered(2);
		storyGeneration.openGate();

		List<Integer> statuses = new ArrayList<>(List.of(await(first).getResponse().getStatus(),
				await(second).getResponse().getStatus()));
		assertThat(statuses).containsExactlyInAnyOrder(201, 409);
		assertThat(storyCount(naejang.journeyId())).isEqualTo(1);
		assertThat(storyGeneration.callCount()).isEqualTo(2);
	}

	// ---- F8

	@Test
	@DisplayName("AC-ST-F8 STY-01 이 Step F 에서 멈춘 사이 STY-05 일기 저장(200) → 게이트 열기 → 201, 행 1개, content=스텁 문구, diaryContent=방금 저장한 일기")
	void diarySavedDuringGeneration() throws Exception {
		Caller owner = newGuest();
		Naejang naejang = insertNaejang(owner.userId(), TRIP_MEMO, true);
		storyGeneration.closeGate();

		Future<MvcResult> creating = postStoryAsync(owner.token(), naejang.journeyId());
		assertStubEntered(1);
		ApiJson.successData(putDiary(owner.token(), naejang.journeyId(), jsonBody("diaryContent", "생성 중에 쓴 일기")),
				200);
		storyGeneration.openGate();

		JsonNode data = ApiJson.successData(await(creating), 201);
		assertThat(data.get("content").stringValue()).isEqualTo(ScriptableStoryGeneration.DEFAULT_STORY);
		assertThat(data.get("diaryContent").stringValue()).isEqualTo("생성 중에 쓴 일기");
		assertThat(storyCount(naejang.journeyId())).isEqualTo(1);
	}

	// ---- F9

	@Test
	@DisplayName("AC-ST-F9 Step F 대기 중 JDBC 로 Journey 삭제 → 404 JOURNEY_NOT_FOUND, travel_story 행 없음")
	void journeyDeletedDuringGeneration() throws Exception {
		Caller owner = newGuest();
		Naejang naejang = insertNaejang(owner.userId(), TRIP_MEMO, true);
		storyGeneration.closeGate();

		Future<MvcResult> creating = postStoryAsync(owner.token(), naejang.journeyId());
		assertStubEntered(1);
		jdbc.update("delete from journey where journey_id = cast(? as uuid)", naejang.journeyId().toString());
		storyGeneration.openGate();

		ApiJson.error(await(creating), ErrorCode.JOURNEY_NOT_FOUND);
		assertThat(storyCount(naejang.journeyId())).isZero();
	}
}
