package com.npjourney.journey.integration;

import static com.npjourney.journey.integration.EditFixtures.spot;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.event.ReasonGenerationRunner;
import com.npjourney.journey.integration.JourneyPortStubs.ScriptableReasonGeneration.ReasonCall;
import com.npjourney.journey.service.JourneyEditedEvent;
import com.npjourney.pipeline.dto.ReasonResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import java.lang.reflect.Method;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.context.event.ApplicationEvents;
import org.springframework.test.context.event.RecordApplicationEvents;
import org.springframework.test.util.AopTestUtils;
import tools.jackson.databind.JsonNode;

/**
 * 편집 후 Step E(통합). Step E 스텁은 기본 게이트 닫힘이다. 결과를 보는 테스트만 respondWith·release·failWith 를 쓰고
 * "정확히 1회"·"0회"는 스텁 호출 기록과 ApplicationEvents 로 증명한다(sleep 없음). 새로 만든 이유 문구는 "새이유:{장소명}" 이라
 * 저장 위치가 틀리면(엉뚱한 항목) 단언이 깨진다.
 */
@RecordApplicationEvents
@DisplayName("편집 후 Step E (통합: Testcontainers PostgreSQL, 게이트 스텁, 결정적)")
class JourneyEditStepEIntegrationTest extends JourneyEditIntegrationSupport {

	private static final String NEW_PREFIX = "새이유:";

	@Autowired
	private ApplicationEvents applicationEvents;
	@Autowired
	private ReasonGenerationRunner runner;

	/** 슬롯마다 "새이유:{장소명}". */
	private static List<ReasonResultDto> byPlaceName(TimelineDto timeline) {
		return timeline.slots().stream()
				.map(slot -> new ReasonResultDto(slot.seqNo(), NEW_PREFIX + slot.placeName())).toList();
	}

	private String reasonOfItem(long itemId) {
		return jdbc.queryForObject("select recommend_reason from journey_item where item_id = ?", String.class,
				itemId);
	}

	private int trackedEditRevisions() throws Exception {
		Object target = AopUtils.isAopProxy(runner) ? AopTestUtils.getUltimateTargetObject(runner) : runner;
		Method hook = ReasonGenerationRunner.class.getDeclaredMethod("trackedEditRevisionCount");
		hook.setAccessible(true);
		return (int) hook.invoke(target);
	}

	private long newItemIdAt(JsonNode applyData, int index) {
		JsonNode itemId = applyData.get("items").get(index).get("itemId");
		assertThat(itemId.isNull()).as("적용 응답의 새 항목은 itemId 가 있다").isFalse();
		return itemId.longValue();
	}

	// ---- S1 ----

	@Test
	@DisplayName("AC-ED-S1 2번 REPLACE + 맨 뒤 ADD: 응답은 PENDING·새 두 항목 이유 null·나머지 이유 그대로, 게이트를 열면 generate 정확히 1회(전체 슬롯·빈 후보)·새 두 항목만 저장·DONE")
	void regeneratesOnlyChangedItems() throws Exception {
		EditCase editCase = newEditCase();
		List<String> keptReasons = itemRows(editCase.id()).stream().map(ItemRow::recommendReason).toList();

		JsonNode data = ApiJson.successData(
				applyEdit(editCase.token(), editCase.id(), ops(replaceOp(editCase.itemId(2), spot(6)), addOp(spot(7), 5))),
				200);

		assertThat(data.get("reasonStatus").stringValue()).isEqualTo("PENDING");
		JsonNode items = data.get("items");
		assertThat(items.get(1).get("recommendReason").isNull()).isTrue();
		assertThat(items.get(5).get("recommendReason").isNull()).isTrue();
		for (int index : new int[] {0, 2, 3, 4}) {
			assertThat(items.get(index).get("recommendReason").stringValue()).isEqualTo(keptReasons.get(index));
		}
		ReasonCall call = reasonGeneration.awaitCalls(1).get(0);
		assertThat(call.timeline().slots()).hasSize(6);
		assertThat(call.candidates()).isEmpty();
		reasonGeneration.respondWith(JourneyEditStepEIntegrationTest::byPlaceName);
		reasonGeneration.release();

		awaitReasonStatus(editCase.id(), "DONE");

		assertThat(reasonGeneration.count()).as("generate 는 대상 수가 아니라 정확히 1회").isEqualTo(1);
		long replacedId = newItemIdAt(data, 1);
		long addedId = newItemIdAt(data, 5);
		assertThat(reasonOfItem(replacedId)).isEqualTo(NEW_PREFIX + spot(6).name());
		assertThat(reasonOfItem(addedId)).isEqualTo(NEW_PREFIX + spot(7).name());
		for (int seqNo : new int[] {1, 3, 4, 5}) {
			assertThat(reasonOfItem(editCase.itemId(seqNo))).as("유지 항목 %d 의 이유", seqNo)
					.isEqualTo(spot(seqNo).reasonText());
		}
		assertThat(failureEvents(editCase.id())).isEmpty();
	}

	// ---- S2 ----

	@Test
	@DisplayName("AC-ED-S2 REMOVE·REORDER 만이고 편집 전 DONE 이면 reasonStatus 는 DONE 유지, generate 0회, JourneyEditedEvent 0건")
	void noTargetsMeansNoStepE() throws Exception {
		EditCase editCase = newEditCase();

		ApiJson.successData(applyEdit(editCase.token(), editCase.id(), ops(removeOp(editCase.itemId(5)),
				reorderOp(editCase.itemId(2), editCase.itemId(1), editCase.itemId(3), editCase.itemId(4)))), 200);
		JsonNode data = ApiJson.successData(applyEdit(editCase.token(), editCase.id(),
				ops(reorderOp(editCase.itemId(1), editCase.itemId(2), editCase.itemId(3), editCase.itemId(4)))), 200);

		assertThat(data.get("reasonStatus").stringValue()).isEqualTo("DONE");
		assertThat(journeyRow(editCase.id()).reasonStatus()).isEqualTo("DONE");
		assertThat(applicationEvents.stream(JourneyEditedEvent.class).count()).isZero();
		assertThat(reasonGeneration.count()).isZero();
	}

	// ---- S3 ----

	@Test
	@DisplayName("AC-ED-S3 편집 전 FAILED: 이유가 NULL 인 유지 항목(1·2번)만 재생성 대상에 더해지고 이유가 있는 항목(3·4번)은 그대로다")
	void nullReasonsAreBackfilledWhenPreviousStatusWasNotDone() throws Exception {
		EditCase editCase = newEditCase(EditFixtures.scenario().reasonStatus(ReasonStatus.FAILED));
		jdbc.update("update journey_item set recommend_reason = null where item_id in (?, ?)", editCase.itemId(1),
				editCase.itemId(2));

		JsonNode data = ApiJson.successData(
				applyEdit(editCase.token(), editCase.id(), ops(removeOp(editCase.itemId(5)))), 200);

		assertThat(data.get("reasonStatus").stringValue()).isEqualTo("PENDING");
		reasonGeneration.awaitCalls(1);
		reasonGeneration.respondWith(JourneyEditStepEIntegrationTest::byPlaceName);
		reasonGeneration.release();
		awaitReasonStatus(editCase.id(), "DONE");
		assertThat(reasonOfItem(editCase.itemId(1))).isEqualTo(NEW_PREFIX + spot(1).name());
		assertThat(reasonOfItem(editCase.itemId(2))).isEqualTo(NEW_PREFIX + spot(2).name());
		assertThat(reasonOfItem(editCase.itemId(3))).isEqualTo(spot(3).reasonText());
		assertThat(reasonOfItem(editCase.itemId(4))).isEqualTo(spot(4).reasonText());
	}

	// ---- S4 ----

	@Test
	@DisplayName("AC-ED-S4 JRN-01 의 Step E 가 대기 중일 때 1번을 REMOVE(seqNo 재부여)하면 생성 때의 결과는 어떤 항목도 바꾸지 못하고, 편집 때의 실행이 itemId 로 채워 DONE 이 된다")
	void creationRunCannotOverwriteAfterEdit() throws Exception {
		NewJourney created = createFullJourney();
		reasonGeneration.awaitCalls(1);
		List<ItemRow> before = itemRows(created.journeyId());
		long firstId = before.get(0).itemId();
		CountDownLatch createRunMayFinish = new CountDownLatch(1);
		reasonGeneration.respondWith(timeline -> {
			String prefix = timeline.slots().size() == 3 ? "생성:" : "편집:";
			if (timeline.slots().size() == 3) {
				try {
					createRunMayFinish.await(10, TimeUnit.SECONDS);
				}
				catch (InterruptedException e) {
					Thread.currentThread().interrupt();
				}
			}
			return timeline.slots().stream()
					.map(slot -> new ReasonResultDto(slot.seqNo(), prefix + slot.placeName())).toList();
		});

		JsonNode data = ApiJson.successData(
				applyEdit(created.owner().token(), created.journeyId(), ops(removeOp(firstId))), 200);
		assertThat(data.get("items").size()).isEqualTo(2);
		reasonGeneration.awaitCalls(2);
		reasonGeneration.release();
		awaitReasonStatus(created.journeyId(), "DONE");
		createRunMayFinish.countDown();
		stepEExecutorProbe.awaitIdle();

		List<ItemRow> after = itemRows(created.journeyId());
		assertThat(after).hasSize(2);
		for (ItemRow row : after) {
			assertThat(row.recommendReason()).as("%s 의 이유", row.placeName()).isEqualTo("편집:" + row.placeName());
		}
		assertThat(journeyRow(created.journeyId()).reasonStatus()).isEqualTo("DONE");
		assertThat(failureEvents(created.journeyId())).isEmpty();
	}

	// ---- S5 ----

	@Test
	@DisplayName("AC-ED-S5 편집 직후 Step E 가 대기 중일 때 그 새 항목을 REMOVE 하면 결과가 도착해도 그 id 에는 저장되지 않고 유지 항목 이유는 그대로이며 DONE 이다")
	void resultsForRemovedNewItemsAreDropped() throws Exception {
		EditCase editCase = newEditCase();
		JsonNode first = ApiJson.successData(
				applyEdit(editCase.token(), editCase.id(), ops(addOp(spot(6), 5))), 200);
		long addedId = newItemIdAt(first, 5);
		reasonGeneration.awaitCalls(1);

		JsonNode second = ApiJson.successData(
				applyEdit(editCase.token(), editCase.id(), ops(removeOp(addedId))), 200);
		assertThat(second.get("reasonStatus").stringValue()).as("대상이 없는 편집은 상태를 바꾸지 않는다")
				.isEqualTo("PENDING");
		reasonGeneration.respondWith(JourneyEditStepEIntegrationTest::byPlaceName);
		reasonGeneration.release();

		awaitReasonStatus(editCase.id(), "DONE");
		stepEExecutorProbe.awaitIdle();
		assertThat(jdbc.queryForObject("select count(*) from journey_item where item_id = ?", Integer.class,
				addedId)).isZero();
		for (int seqNo = 1; seqNo <= 5; seqNo++) {
			assertThat(reasonOfItem(editCase.itemId(seqNo))).isEqualTo(spot(seqNo).reasonText());
		}
		assertThat(failureEvents(editCase.id())).isEmpty();
	}

	@Test
	@DisplayName("AC-ED-S5 REPLACE 로 새 행이 된 항목을 다음 편집이 다시 REPLACE 하면 이전 새 행에는 저장되지 않고 마지막 새 행에만 이유가 생긴다")
	void resultsForReplacedNewRowsAreDropped() throws Exception {
		EditCase editCase = newEditCase();
		JsonNode first = ApiJson.successData(
				applyEdit(editCase.token(), editCase.id(), ops(replaceOp(editCase.itemId(2), spot(6)))), 200);
		long firstNewId = newItemIdAt(first, 1);
		reasonGeneration.awaitCalls(1);

		JsonNode second = ApiJson.successData(
				applyEdit(editCase.token(), editCase.id(), ops(replaceOp(firstNewId, spot(7)))), 200);
		long secondNewId = newItemIdAt(second, 1);
		reasonGeneration.respondWith(JourneyEditStepEIntegrationTest::byPlaceName);
		reasonGeneration.release();

		awaitReasonStatus(editCase.id(), "DONE");
		stepEExecutorProbe.awaitIdle();
		assertThat(secondNewId).isNotEqualTo(firstNewId);
		assertThat(jdbc.queryForObject("select count(*) from journey_item where item_id = ?", Integer.class,
				firstNewId)).isZero();
		assertThat(reasonOfItem(secondNewId)).isEqualTo(NEW_PREFIX + spot(7).name());
		assertThat(failureEvents(editCase.id())).isEmpty();
	}

	// ---- S6 ----

	@Test
	@DisplayName("AC-ED-S6 편집 A 의 Step E 가 대기 중일 때 편집 B 를 적용하면 A 의 결과는 폐기되고(FAILED 기록 없음) B 의 결과가 A 의 대상(이유 NULL)까지 채워 DONE 이며 레지스트리는 비어 있다")
	void latestEditWins() throws Exception {
		EditCase editCase = newEditCase();
		JsonNode a = ApiJson.successData(
				applyEdit(editCase.token(), editCase.id(), ops(replaceOp(editCase.itemId(2), spot(6)))), 200);
		long aNewId = newItemIdAt(a, 1);
		reasonGeneration.awaitCalls(1);

		JsonNode b = ApiJson.successData(
				applyEdit(editCase.token(), editCase.id(), ops(replaceOp(editCase.itemId(4), spot(7)))), 200);
		long bNewId = newItemIdAt(b, 3);
		reasonGeneration.awaitCalls(2);
		reasonGeneration.respondWith(JourneyEditStepEIntegrationTest::byPlaceName);
		reasonGeneration.release();

		awaitReasonStatus(editCase.id(), "DONE");
		stepEExecutorProbe.awaitIdle();
		assertThat(reasonOfItem(aNewId)).as("A 의 대상(이유 NULL)을 B 가 채운다").isEqualTo(NEW_PREFIX + spot(6).name());
		assertThat(reasonOfItem(bNewId)).isEqualTo(NEW_PREFIX + spot(7).name());
		assertThat(reasonOfItem(editCase.itemId(1))).isEqualTo(spot(1).reasonText());
		assertThat(failureEvents(editCase.id())).isEmpty();
		assertThat(trackedEditRevisions()).as("완료 후 최신 편집 레지스트리는 비어 있다").isZero();
	}

	// ---- S7: 포트 실패 ----

	@Test
	@DisplayName("AC-ED-S7 포트가 LLM_CALL_FAILED 를 던져도 EDT-02 는 200(PENDING)이고 이어 FAILED·event_log reason_generation_failed 1행(cause=LLM_CALL_FAILED), 유지 항목의 이유는 그대로다")
	void llmFailureIsRecorded() throws Exception {
		EditCase editCase = newEditCase();
		reasonGeneration.failWith(new BusinessException(ErrorCode.LLM_CALL_FAILED));

		JsonNode data = ApiJson.successData(
				applyEdit(editCase.token(), editCase.id(), ops(addOp(spot(6), 5))), 200);
		assertThat(data.get("reasonStatus").stringValue()).isEqualTo("PENDING");
		reasonGeneration.release();

		awaitReasonStatus(editCase.id(), "FAILED");
		assertSingleFailure(editCase, "LLM_CALL_FAILED");
		for (int seqNo = 1; seqNo <= 5; seqNo++) {
			assertThat(reasonOfItem(editCase.itemId(seqNo))).isEqualTo(spot(seqNo).reasonText());
		}
		assertThat(itemRows(editCase.id()).get(5).recommendReason()).isNull();
	}

	@Test
	@DisplayName("AC-ED-S7 포트가 RuntimeException 을 던지면 cause=PORT_ERROR 로 기록되고 EDT-02 응답·일정은 정상이다")
	void portErrorIsRecorded() throws Exception {
		EditCase editCase = newEditCase();
		reasonGeneration.failWith(new IllegalStateException("포트-비밀-6b2f"));

		JsonNode data = ApiJson.successData(
				applyEdit(editCase.token(), editCase.id(), ops(replaceOp(editCase.itemId(3), spot(6)))), 200);
		reasonGeneration.release();

		awaitReasonStatus(editCase.id(), "FAILED");
		assertSingleFailure(editCase, "PORT_ERROR");
		assertThat(data.get("items").size()).isEqualTo(5);
		assertThat(data.get("items").get(2).get("placeRefId").longValue()).isEqualTo(spot(6).placeRefId());
		assertThat(itemRows(editCase.id())).hasSize(5);
	}

	private void assertSingleFailure(EditCase editCase, String cause) {
		List<FailureEvent> events = failureEvents(editCase.id());
		assertThat(events).hasSize(1);
		FailureEvent event = events.get(0);
		assertThat(event.userId()).isEqualTo(editCase.owner().userId());
		assertThat(event.sessionId()).isEqualTo(editCase.sessionId());
		assertThat(event.journeyId()).isEqualTo(editCase.journey().journeyId());
		assertThat(ApiJson.keys(event.payload())).containsExactly("cause", "journeyId");
		assertThat(event.payload().get("cause").stringValue()).isEqualTo(cause);
	}

	// ---- S9 ----

	@Test
	@DisplayName("AC-ED-S9 편집 후 generate 는 트랜잭션 밖·가상 스레드에서 호출되고 timeline 슬롯이 응답 items 와 같으며 candidates 가 비어 있고 입력에 userId·sessionId·출발지가 없다")
	void generateCallEnvironment() throws Exception {
		EditCase editCase = newEditCase();

		JsonNode data = ApiJson.successData(
				applyEdit(editCase.token(), editCase.id(), ops(replaceOp(editCase.itemId(2), spot(6)))), 200);

		ReasonCall call = reasonGeneration.awaitCalls(1).get(0);
		assertThat(call.transactionActive()).isFalse();
		assertThat(call.virtualThread()).isTrue();
		assertThat(call.candidates()).isEmpty();
		List<JsonNode> items = new java.util.ArrayList<>();
		data.get("items").forEach(items::add);
		assertThat(call.timeline().slots()).hasSize(items.size());
		for (int index = 0; index < items.size(); index++) {
			assertThat(call.timeline().slots().get(index).seqNo()).isEqualTo(index + 1);
			assertThat(call.timeline().slots().get(index).placeRefId())
					.isEqualTo(items.get(index).get("placeRefId").longValue());
			assertThat(call.timeline().slots().get(index).arrival().toInstant())
					.isEqualTo(instantOf(items.get(index).get("arrivalTime")));
		}
		String text = call.timeline().toString();
		assertThat(text).doesNotContain(editCase.owner().userId()).doesNotContain(editCase.sessionId())
				.doesNotContain(ORIGIN_NAME);
		int active = reasonGeneration.activeConnectionsNow();
		if (active >= 0) {
			assertThat(active).as("포트 호출 중 요청 흐름이 DB 커넥션을 쥐고 있지 않다").isZero();
		}
	}

	// ---- S15 ----

	@Test
	@DisplayName("AC-ED-S15 같은 Journey 에 REPLACE 를 두 번 연속 적용(게이트 열림)하면 편집마다 새 itemId, 최종 DONE, 새 항목마다 이유가 있고 실패 행은 0 이다")
	void repeatedEditsEndDone() throws Exception {
		EditCase editCase = newEditCase();
		reasonGeneration.respondWith(JourneyEditStepEIntegrationTest::byPlaceName);
		reasonGeneration.release();

		JsonNode first = ApiJson.successData(
				applyEdit(editCase.token(), editCase.id(), ops(replaceOp(editCase.itemId(2), spot(6)))), 200);
		long firstNewId = newItemIdAt(first, 1);
		awaitReasonStatus(editCase.id(), "DONE");
		stepEExecutorProbe.awaitIdle();
		JsonNode second = ApiJson.successData(
				applyEdit(editCase.token(), editCase.id(), ops(replaceOp(firstNewId, spot(7)))), 200);
		long secondNewId = newItemIdAt(second, 1);
		awaitReasonStatus(editCase.id(), "DONE");
		stepEExecutorProbe.awaitIdle();

		assertThat(secondNewId).isNotEqualTo(firstNewId);
		assertThat(reasonOfItem(secondNewId)).isEqualTo(NEW_PREFIX + spot(7).name());
		assertThat(itemRows(editCase.id())).extracting(ItemRow::recommendReason).doesNotContainNull();
		assertThat(failureEvents(editCase.id())).isEmpty();
		assertThat(journeyRow(editCase.id()).reasonStatus()).isEqualTo("DONE");
	}
}
