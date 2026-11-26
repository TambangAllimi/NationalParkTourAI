package com.npjourney.journey.integration;

import static com.npjourney.journey.integration.EditFixtures.spot;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.event.ReasonGenerationRunner;
import com.npjourney.journey.integration.JourneyPortStubs.ScriptableReasonGeneration.ReasonCall;
import com.npjourney.pipeline.dto.ReasonResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import java.lang.reflect.Method;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.aop.support.AopUtils;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.util.AopTestUtils;
import tools.jackson.databind.JsonNode;

/**
 * 재계획 확정 후 Step E(통합, AC-RP-S1·S3·S4·S5·S6·S7). Step E 스텁은 기본 게이트 닫힘이다. 결과를 보는 테스트만
 * respondWith·release·failWith 를 쓰고 "정확히 1회"는 스텁 호출 기록으로 증명한다. 새로 만든 이유 문구는 "새이유:{장소명}" 이라
 * 저장 위치가 틀리면(엉뚱한 항목) 단언이 깨진다. 호출자 타임아웃·실행기 포화는 별도 컨텍스트 클래스가 본다.
 */
@DisplayName("재계획 후 Step E (통합: Testcontainers PostgreSQL, 게이트 스텁, 결정적)")
class ReplanStepEIntegrationTest extends ReplanIntegrationSupport {

	private static final String NEW_PREFIX = "새이유:";
	private static final GeoPointDto NAEJANGSAN_AREA = new GeoPointDto(35.4890, 126.8890);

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

	private EditCase frozenCaseWithPool() throws Exception {
		EditCase editCase = newFrozenCase();
		usePool(poolWithFrozenPlaces());
		return editCase;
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

	// =====================================================================
	// S1 새 항목만 재생성
	// =====================================================================

	@Test
	@DisplayName("AC-RP-S1 1·2번 동결 후 확정: 응답은 PENDING·동결 이유는 이전 값 그대로·새 항목 이유 null, 게이트를 열면 generate 정확히 1회(전체 슬롯·빈 후보)·새 항목만 저장·DONE, 동결 항목의 이유·updated_at 불변")
	void regeneratesOnlyNewItems() throws Exception {
		EditCase editCase = frozenCaseWithPool();
		List<String> keptReasons = itemRows(editCase.id()).stream().map(ItemRow::recommendReason).toList();
		OffsetDateTime firstUpdatedAt = itemUpdatedAt(editCase.itemId(1));

		JsonNode data = confirmed(editCase, Req.of(ReplanReason.ADD_REST).at("11:10"));

		assertThat(data.get("reasonStatus").stringValue()).isEqualTo("PENDING");
		JsonNode items = data.get("items");
		for (int index = 0; index < 2; index++) {
			assertThat(items.get(index).get("recommendReason").stringValue()).isEqualTo(keptReasons.get(index));
		}
		for (int index = 2; index < items.size(); index++) {
			assertThat(items.get(index).get("recommendReason").isNull()).isTrue();
		}
		ReasonCall call = reasonGeneration.awaitCalls(1).get(0);
		assertThat(call.timeline().slots()).hasSize(items.size());
		assertThat(call.candidates()).isEmpty();
		reasonGeneration.respondWith(ReplanStepEIntegrationTest::byPlaceName);
		reasonGeneration.release();

		awaitReasonStatus(editCase.id(), "DONE");

		assertThat(reasonGeneration.count()).as("generate 는 대상 수가 아니라 정확히 1회").isEqualTo(1);
		for (int index = 2; index < items.size(); index++) {
			long itemId = items.get(index).get("itemId").longValue();
			assertThat(reasonOfItem(itemId)).isEqualTo(NEW_PREFIX + items.get(index).get("placeName").stringValue());
		}
		assertThat(reasonOfItem(editCase.itemId(1))).isEqualTo(keptReasons.get(0));
		assertThat(reasonOfItem(editCase.itemId(2))).isEqualTo(keptReasons.get(1));
		assertThat(itemUpdatedAt(editCase.itemId(1))).as("동결 1번 행은 Step E 가 건드리지 않는다").isEqualTo(firstUpdatedAt);
		assertThat(failureEvents(editCase.id())).isEmpty();
	}

	// =====================================================================
	// S3 실패해도 200
	// =====================================================================

	@Test
	@DisplayName("AC-RP-S3 포트가 LLM_CALL_FAILED 를 던져도 EDT-06 은 200(PENDING)이고 이어 FAILED·reason_generation_failed 1행(cause=LLM_CALL_FAILED), 동결 항목의 이유는 그대로다")
	void llmFailureIsRecorded() throws Exception {
		EditCase editCase = frozenCaseWithPool();
		reasonGeneration.failWith(new BusinessException(ErrorCode.LLM_CALL_FAILED));

		JsonNode data = confirmed(editCase, Req.of(ReplanReason.DELAY).at("11:10"));
		assertThat(data.get("reasonStatus").stringValue()).isEqualTo("PENDING");
		reasonGeneration.release();

		awaitReasonStatus(editCase.id(), "FAILED");
		assertSingleFailure(editCase, "LLM_CALL_FAILED");
		assertThat(reasonOfItem(editCase.itemId(1))).isEqualTo(spot(1).reasonText());
		assertThat(reasonOfItem(editCase.itemId(2))).isEqualTo(spot(2).reasonText());
		assertThat(itemRows(editCase.id()).subList(2, data.get("items").size()))
				.extracting(ItemRow::recommendReason).containsOnlyNulls();
	}

	@Test
	@DisplayName("AC-RP-S3 포트가 RuntimeException 을 던지면 cause=PORT_ERROR 로 기록되고 EDT-06 응답·일정은 정상이다")
	void portErrorIsRecorded() throws Exception {
		EditCase editCase = frozenCaseWithPool();
		reasonGeneration.failWith(new IllegalStateException("포트-비밀-6b2f"));

		JsonNode data = confirmed(editCase, Req.of(ReplanReason.DELAY).at("11:10"));
		reasonGeneration.release();

		awaitReasonStatus(editCase.id(), "FAILED");
		assertSingleFailure(editCase, "PORT_ERROR");
		assertThat(itemRows(editCase.id())).hasSize(data.get("items").size());
		assertThat(failureEvents(editCase.id()).get(0).payload().toString()).doesNotContain("포트-비밀-6b2f");
	}

	// =====================================================================
	// S4·S5·S6 경합
	// =====================================================================

	@Test
	@DisplayName("AC-RP-S4 JRN-01 의 Step E 가 대기 중일 때 전체 재계획을 확정(seqNo·itemId 전부 교체)하면 생성 때의 결과는 어떤 항목도 바꾸지 못하고, 재계획 때의 실행이 새 항목을 itemId 로 채워 DONE 이 된다")
	void creationRunCannotOverwriteAfterReplan() throws Exception {
		NewJourney created = createFullJourney();
		reasonGeneration.awaitCalls(1);
		reasonGeneration.respondWith(timeline -> {
			boolean replanRun = !timeline.slots().get(0).arrival().isBefore(time("12:00"));
			String prefix = replanRun ? "재계획:" : "생성:";
			return timeline.slots().stream()
					.map(slot -> new ReasonResultDto(slot.seqNo(), prefix + slot.placeName())).toList();
		});

		JsonNode data = ApiJson.successData(callConfirm(created.owner().token(), created.journeyId(),
				Req.of(ReplanReason.DELAY).at("12:00").from(NAEJANGSAN_AREA).json()), 200);
		assertThat(data.get("items").size()).isGreaterThan(0);
		assertThat(data.get("reasonStatus").stringValue()).isEqualTo("PENDING");
		reasonGeneration.awaitCalls(2);
		reasonGeneration.release();
		awaitReasonStatus(created.journeyId(), "DONE");
		stepEExecutorProbe.awaitIdle();

		List<ItemRow> after = itemRows(created.journeyId());
		assertThat(after).hasSize(data.get("items").size());
		for (ItemRow row : after) {
			assertThat(row.recommendReason()).as("%s 의 이유", row.placeName()).isEqualTo("재계획:" + row.placeName());
		}
		assertThat(journeyRow(created.journeyId()).reasonStatus()).isEqualTo("DONE");
		assertThat(failureEvents(created.journeyId())).isEmpty();
	}

	@Test
	@DisplayName("AC-RP-S5 재계획 확정의 Step E 가 대기 중일 때 EDT-02 편집을 적용하면 재계획 실행의 결과는 폐기(FAILED 기록 없음)되고 편집 실행이 이유 NULL 항목을 채워 DONE 이며 레지스트리는 비어 있다")
	void latestEditWinsOverEarlierReplan() throws Exception {
		EditCase editCase = frozenCaseWithPool();
		JsonNode replanned = confirmed(editCase, Req.of(ReplanReason.DELAY).at("11:10"));
		reasonGeneration.awaitCalls(1);
		long firstNewId = replanned.get("items").get(2).get("itemId").longValue();

		JsonNode edited = ApiJson.successData(
				applyEdit(editCase.token(), editCase.id(), ops(replaceOp(firstNewId, spot(6)))), 200);
		reasonGeneration.awaitCalls(2);
		reasonGeneration.respondWith(ReplanStepEIntegrationTest::byPlaceName);
		reasonGeneration.release();

		awaitReasonStatus(editCase.id(), "DONE");
		stepEExecutorProbe.awaitIdle();
		for (int index = 2; index < edited.get("items").size(); index++) {
			JsonNode item = edited.get("items").get(index);
			assertThat(reasonOfItem(item.get("itemId").longValue())).as("%d 번 항목", index + 1)
					.isEqualTo(NEW_PREFIX + item.get("placeName").stringValue());
		}
		assertThat(reasonOfItem(editCase.itemId(1))).isEqualTo(spot(1).reasonText());
		assertThat(failureEvents(editCase.id())).isEmpty();
		assertThat(trackedEditRevisions()).as("완료 후 최신 편집 레지스트리는 비어 있다").isZero();
	}

	@Test
	@DisplayName("AC-RP-S5 편집 적용의 Step E 가 대기 중일 때 전체 재계획을 확정하면 편집 실행의 결과는 폐기되고 재계획 실행이 모든 새 항목을 채워 DONE 이다")
	void latestReplanWinsOverEarlierEdit() throws Exception {
		EditCase editCase = newFullCase();
		usePool(richPool());
		ApiJson.successData(applyEdit(editCase.token(), editCase.id(), ops(replaceOp(editCase.itemId(2), spot(6)))),
				200);
		reasonGeneration.awaitCalls(1);

		JsonNode replanned = confirmed(editCase, Req.of(ReplanReason.DELAY).at("09:30"));
		reasonGeneration.awaitCalls(2);
		reasonGeneration.respondWith(ReplanStepEIntegrationTest::byPlaceName);
		reasonGeneration.release();

		awaitReasonStatus(editCase.id(), "DONE");
		stepEExecutorProbe.awaitIdle();
		assertThat(itemRows(editCase.id())).hasSize(replanned.get("items").size());
		for (JsonNode item : replanned.get("items")) {
			assertThat(reasonOfItem(item.get("itemId").longValue()))
					.isEqualTo(NEW_PREFIX + item.get("placeName").stringValue());
		}
		assertThat(failureEvents(editCase.id())).isEmpty();
		assertThat(trackedEditRevisions()).isZero();
	}

	@Test
	@DisplayName("AC-RP-S6 같은 Journey 에 재계획을 두 번 연속 확정(게이트 열림)하면 매번 새 itemId, 최종 DONE, 새 항목마다 이유가 있고 실패 행은 0 이다")
	void repeatedReplansEndDone() throws Exception {
		EditCase editCase = newFullCase();
		usePool(richPool());
		reasonGeneration.respondWith(ReplanStepEIntegrationTest::byPlaceName);
		reasonGeneration.release();

		JsonNode first = confirmed(editCase, Req.of(ReplanReason.DELAY).at("09:00"));
		awaitReasonStatus(editCase.id(), "DONE");
		stepEExecutorProbe.awaitIdle();
		JsonNode second = confirmed(editCase, Req.of(ReplanReason.ADD_REST).at("09:30"));
		awaitReasonStatus(editCase.id(), "DONE");
		stepEExecutorProbe.awaitIdle();

		assertThat(itemIds(second.get("items"))).doesNotContainAnyElementsOf(itemIds(first.get("items")));
		assertThat(itemRows(editCase.id())).extracting(ItemRow::recommendReason).doesNotContainNull();
		for (JsonNode item : second.get("items")) {
			assertThat(reasonOfItem(item.get("itemId").longValue()))
					.isEqualTo(NEW_PREFIX + item.get("placeName").stringValue());
		}
		assertThat(failureEvents(editCase.id())).isEmpty();
		assertThat(journeyRow(editCase.id()).reasonStatus()).isEqualTo("DONE");
		assertThat(editLogs(editCase.id())).hasSize(2);
	}

	// =====================================================================
	// S7 호출 환경
	// =====================================================================

	@Test
	@DisplayName("AC-RP-S7 재계획 후 generate 는 트랜잭션 밖·가상 스레드에서 호출되고 timeline 슬롯이 응답 items 와 같으며 candidates 가 비어 있고 입력에 userId·sessionId·현재 위치·출발지가 없다")
	void generateCallEnvironment() throws Exception {
		EditCase editCase = frozenCaseWithPool();

		JsonNode data = confirmed(editCase, Req.of(ReplanReason.DELAY).at("11:10"));

		ReasonCall call = reasonGeneration.awaitCalls(1).get(0);
		assertThat(call.transactionActive()).isFalse();
		assertThat(call.virtualThread()).isTrue();
		assertThat(call.candidates()).isEmpty();
		JsonNode items = data.get("items");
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
				.doesNotContain(ORIGIN_NAME).doesNotContain("35.8123").doesNotContain("127.1456");
		int active = reasonGeneration.activeConnectionsNow();
		if (active >= 0) {
			assertThat(active).as("포트 호출 중 요청 흐름이 DB 커넥션을 쥐고 있지 않다").isZero();
		}
	}
}
