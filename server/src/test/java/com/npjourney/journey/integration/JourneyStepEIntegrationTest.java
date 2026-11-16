package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import ch.qos.logback.classic.spi.ILoggingEvent;
import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.event.JourneyCreatedEventListener;
import com.npjourney.journey.event.ReasonGenerationRunner;
import com.npjourney.journey.integration.JourneyDbFixtures.ItemSpec;
import com.npjourney.journey.integration.JourneyDbFixtures.JourneySpec;
import com.npjourney.journey.integration.JourneyPortStubs.ScriptableReasonGeneration.ReasonCall;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.journey.service.ReasonFailureCause;
import com.npjourney.pipeline.dto.ReasonResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.engine.JourneyEngine;
import com.npjourney.pipeline.orchestration.LogCapture;
import java.time.Clock;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Function;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.ApplicationContext;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;
import tools.jackson.databind.JsonNode;

/**
 * Step E 비동기 후속 실행(AC-JR-A1~A5, A8, A10, A13~A15, A18~A19, D10). 실행기는 기본 설정(풀 2·큐 50·타임아웃 30초)이고
 * 포트 스텁은 게이트 방식이다. 부정·횟수 단언은 sleep 이 아니라 상태 도달(Eventually)과 동기 호출 기록으로 한다.
 */
@DisplayName("Step E 비동기 후속 실행 (통합: 게이트 스텁·실제 PostgreSQL)")
class JourneyStepEIntegrationTest extends JourneyIntegrationSupport {

	private static final Set<String> FAILURE_PAYLOAD_KEYS = Set.of("journeyId", "cause");

	@Autowired
	private ApplicationContext context;
	@Autowired
	private JourneyService journeyService;
	@Autowired
	private PlatformTransactionManager transactionManager;

	/** 모든 슬롯에 같은 이유를 돌려주는 응답. */
	private static List<ReasonResultDto> everySlotWith(TimelineDto timeline, String reason) {
		return timeline.slots().stream().map(slot -> new ReasonResultDto(slot.seqNo(), reason)).toList();
	}

	private void assertNoReasonsStored(String journeyId) {
		assertThat(itemRows(journeyId)).extracting(ItemRow::recommendReason).containsOnlyNulls();
	}

	// ---- AC-JR-A1 ~ A5 ----

	@Test
	@DisplayName("AC-JR-A1 정상: 201 응답은 PENDING·이유 null, 이후 DONE 이 되고 추천 이유가 seq 1,2,3 순으로 이유-1..3 으로 저장되며 실패 행 0, generate 정확히 1회, GET 도 DONE")
	void savesReasonsPerSlotAndMarksDone() throws Exception {
		reasonGeneration.release();

		NewJourney created = createFullJourney();

		assertThat(created.data().get("reasonStatus").stringValue()).isEqualTo("PENDING");
		for (JsonNode item : created.data().get("items")) {
			assertThat(item.get("recommendReason").isNull()).isTrue();
		}
		awaitReasonStatus(created.journeyId(), "DONE");
		assertThat(itemRows(created.journeyId())).extracting(ItemRow::seqNo).containsExactly(1, 2, 3);
		assertThat(itemRows(created.journeyId())).extracting(ItemRow::recommendReason)
				.containsExactly("이유-1", "이유-2", "이유-3");
		assertThat(failureEvents(created.journeyId())).isEmpty();
		assertThat(reasonGeneration.count()).isEqualTo(1);
		JsonNode detail = ApiJson.successData(getJourney(created.owner().token(), created.journeyId()), 200);
		assertThat(detail.get("reasonStatus").stringValue()).isEqualTo("DONE");
		assertThat(detail.get("items")).extracting(item -> item.get("recommendReason").stringValue())
				.containsExactly("이유-1", "이유-2", "이유-3");
	}

	@Test
	@DisplayName("AC-JR-A2 일부 슬롯만 반환하면 DONE 이고 반환되지 않은 항목의 recommend_reason 은 NULL, GET 응답에서 그 키는 존재하며 null 이다")
	void savesOnlyReturnedSlots() throws Exception {
		reasonGeneration.release();
		reasonGeneration.respondWith(timeline -> timeline.slots().stream().filter(slot -> slot.seqNo() != 2)
				.map(slot -> new ReasonResultDto(slot.seqNo(), "이유-" + slot.seqNo())).toList());

		NewJourney created = createFullJourney();

		awaitReasonStatus(created.journeyId(), "DONE");
		assertThat(itemRows(created.journeyId())).extracting(ItemRow::recommendReason)
				.containsExactly("이유-1", null, "이유-3");
		JsonNode detail = ApiJson.successData(getJourney(created.owner().token(), created.journeyId()), 200);
		JsonNode second = detail.get("items").get(1);
		assertThat(second.has("recommendReason")).isTrue();
		assertThat(second.get("recommendReason").isNull()).isTrue();
		assertThat(detail.get("items").get(0).get("recommendReason").stringValue()).isEqualTo("이유-1");
	}

	@Test
	@DisplayName("AC-JR-A3 포트가 BusinessException(LLM_CALL_FAILED) → JRN-01 은 201, FAILED, event_log 정확히 1행(user·session·journey·payload 2키, cause=LLM_CALL_FAILED), 이유 NULL, 응답에 cause 없음")
	void portFailureRecordsFailedStateWithOneEventRow() throws Exception {
		reasonGeneration.release();
		reasonGeneration.failWith(new BusinessException(ErrorCode.LLM_CALL_FAILED));

		NewJourney created = createFullJourney();

		assertThat(created.data().get("reasonStatus").stringValue()).isEqualTo("PENDING");
		awaitReasonStatus(created.journeyId(), "FAILED");
		assertSingleFailureEvent(created, "LLM_CALL_FAILED");
		assertNoReasonsStored(created.journeyId());
		var detailResult = getJourney(created.owner().token(), created.journeyId());
		JsonNode detail = ApiJson.successData(detailResult, 200);
		assertThat(detail.get("reasonStatus").stringValue()).isEqualTo("FAILED");
		assertThat(ApiJson.bodyText(detailResult)).doesNotContain("LLM_CALL_FAILED").doesNotContain("cause");
	}

	@Test
	@DisplayName("AC-JR-A4 일반 예외(RuntimeException) → 201, FAILED, cause=PORT_ERROR, payload·모든 로그에 예외 메시지가 없고 로그에는 errorType=RuntimeException 이 있다")
	void genericExceptionIsRecordedWithoutLeakingItsMessage() throws Exception {
		String secret = "비밀-예외-9f2a";
		reasonGeneration.release();
		reasonGeneration.failWith(new RuntimeException(secret));

		try (LogCapture logs = LogCapture.root()) {
			NewJourney created = createFullJourney();

			awaitReasonStatus(created.journeyId(), "FAILED");
			assertSingleFailureEvent(created, "PORT_ERROR");
			String payloadText = jdbc.queryForObject(
					"select payload::text from event_log where event_type = 'reason_generation_failed' and journey_id = cast(? as uuid)",
					String.class, created.journeyId());
			assertThat(payloadText).doesNotContain(secret);
			List<ILoggingEvent> failedLines = Eventually.await("journey.reason.failed 로그 1줄",
					() -> logs.eventsContaining("journey.reason.failed"), lines -> !lines.isEmpty());
			assertThat(failedLines.get(0).getFormattedMessage()).contains("errorType=RuntimeException");
			assertThat(logs.fullTexts()).noneMatch(text -> text.contains(secret));
		}
	}

	static Stream<Arguments> emptyResults() {
		Function<TimelineDto, List<ReasonResultDto>> none = timeline -> List.of();
		Function<TimelineDto, List<ReasonResultDto>> blankOnly = timeline -> everySlotWith(timeline, "   ");
		Function<TimelineDto, List<ReasonResultDto>> unknownSeqNoOnly = timeline -> List
				.of(new ReasonResultDto(99, "존재하지 않는 슬롯"));
		return Stream.of(Arguments.of("빈 목록", none), Arguments.of("공백뿐인 이유", blankOnly),
				Arguments.of("미지의 seqNo 뿐", unknownSeqNoOnly));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("emptyResults")
	@DisplayName("AC-JR-A5 반영할 슬롯이 하나도 없으면(빈 목록·공백뿐·미지의 seqNo 뿐) FAILED, cause=EMPTY_RESULT, event_log 1행")
	void emptyResultIsFailed(String description, Function<TimelineDto, List<ReasonResultDto>> script) throws Exception {
		reasonGeneration.release();
		reasonGeneration.respondWith(script);

		NewJourney created = createFullJourney();

		awaitReasonStatus(created.journeyId(), "FAILED");
		assertSingleFailureEvent(created, "EMPTY_RESULT");
		assertNoReasonsStored(created.journeyId());
	}

	// ---- AC-JR-A8 ----

	@Test
	@DisplayName("AC-JR-A8 포트가 즉시 성공해도 201 응답의 reasonStatus 는 PENDING 이고 모든 recommendReason 은 null 이다(이후 DB 는 DONE)")
	void createResponseIsAlwaysPending() throws Exception {
		reasonGeneration.release();
		reasonGeneration.respondWith(JourneyPortStubs.ScriptableReasonGeneration::defaultReasons);

		NewJourney created = createFullJourney();

		assertThat(created.data().get("reasonStatus").stringValue()).isEqualTo("PENDING");
		assertThat(created.data().get("items")).allSatisfy(item -> assertThat(item.get("recommendReason").isNull()).isTrue());
		awaitReasonStatus(created.journeyId(), "DONE");
	}

	// ---- AC-JR-A10 ----

	@Test
	@DisplayName("AC-JR-A10 호출 환경: generate 는 트랜잭션 밖의 가상 스레드에서 후보 빈 목록으로 불리고, 타임라인 값이 응답 items·timing 과 같다")
	void portIsCalledOutsideTransactionOnVirtualThreadWithSnapshotTimeline() throws Exception {
		NewJourney created = createFullJourney();

		ReasonCall call = reasonGeneration.awaitCalls(1).get(0);

		assertThat(reasonGeneration.count()).isEqualTo(1);
		assertThat(call.transactionActive()).isFalse();
		assertThat(call.virtualThread()).isTrue();
		assertThat(call.candidates()).isNotNull().isEmpty();
		if (reasonGeneration.activeConnectionsNow() >= 0) {
			// 포트 호출이 게이트에서 진행 중인 동안 Step E 흐름이 DB 커넥션을 쥐고 있지 않다(요청 스레드의 반납을 기다린다).
			Eventually.await("포트 호출 중 Hikari 사용 중 커넥션 수", reasonGeneration::activeConnectionsNow, active -> active == 0);
		}
		JsonNode timing = created.data().get("timing");
		TimelineDto timeline = call.timeline();
		assertThat(timeline.departure().toInstant()).isEqualTo(instantOf(timing.get("departureTime")));
		assertThat(timeline.originTravelMin()).isEqualTo(timing.get("originTravelMin").intValue());
		assertThat(timeline.originTravelEstimated()).isEqualTo(timing.get("originTravelEstimated").booleanValue());
		assertThat(timeline.returnTravelMin()).isEqualTo(timing.get("returnTravelMin").intValue());
		assertThat(timeline.returnTravelEstimated()).isEqualTo(timing.get("returnTravelEstimated").booleanValue());
		assertThat(timeline.returnArrival().toInstant()).isEqualTo(instantOf(timing.get("returnArrivalTime")));
		JsonNode items = created.data().get("items");
		assertThat(timeline.slots()).hasSize(items.size());
		for (int k = 0; k < items.size(); k++) {
			JsonNode item = items.get(k);
			TimelineSlotDto slot = timeline.slots().get(k);
			assertThat(slot.seqNo()).isEqualTo(item.get("seqNo").intValue());
			assertThat(slot.placeRefId()).isEqualTo(item.get("placeRefId").longValue());
			assertThat(slot.placeName()).isEqualTo(item.get("placeName").stringValue());
			assertThat(slot.point().lat()).isEqualTo(item.get("lat").doubleValue());
			assertThat(slot.point().lng()).isEqualTo(item.get("lng").doubleValue());
			assertThat(slot.arrival().toInstant()).isEqualTo(instantOf(item.get("arrivalTime")));
			assertThat(slot.departure().toInstant()).isEqualTo(instantOf(item.get("departureTime")));
			assertThat(slot.stayMin()).isEqualTo(item.get("durationMin").intValue());
			assertThat(slot.travelEstimated()).isEqualTo(item.get("travelEstimated").booleanValue());
		}
	}

	// ---- AC-JR-A13 / A14 / A15 ----

	@Test
	@DisplayName("AC-JR-A13 updateReasons(DB): 맵에 있는 seqNo 만 갱신하고 기존 이유는 보존하며 미지의 seqNo(99)는 무시하고 DONE 이 된다. 없는 Journey 는 예외 없이 끝난다")
	void updateReasonsTouchesOnlyMappedItems() {
		UUID id = fixtures.insertJourneyWithItems(JourneySpec.of(null).withReasonStatus("PENDING"), List.of(
				ItemSpec.standard(1, false), ItemSpec.standard(2, false).withRecommendReason("기존 이유"),
				ItemSpec.standard(3, true)));

		journeyService.updateReasons(id, Map.of(1, "첫째 이유", 99, "미지의 슬롯"));

		assertThat(itemRows(id.toString())).extracting(ItemRow::recommendReason)
				.containsExactly("첫째 이유", "기존 이유", null);
		assertThat(itemRows(id.toString())).hasSize(3);
		assertThat(journeyRow(id.toString()).reasonStatus()).isEqualTo("DONE");
		assertThatCode(() -> journeyService.updateReasons(UUID.randomUUID(), Map.of(1, "아무 값")))
				.doesNotThrowAnyException();
	}

	@Test
	@DisplayName("AC-JR-A14 정규화(통합): 앞뒤 공백 제거, 501자는 500자로 절단, 같은 seqNo 중복은 첫 값만 저장된다")
	void normalizesPortOutputBeforeSaving() throws Exception {
		reasonGeneration.release();
		reasonGeneration.respondWith(timeline -> List.of(new ReasonResultDto(1, "  앞뒤 공백 제거  "),
				new ReasonResultDto(2, "가".repeat(501)), new ReasonResultDto(3, "첫 값"),
				new ReasonResultDto(3, "둘째 값")));

		NewJourney created = createFullJourney();

		awaitReasonStatus(created.journeyId(), "DONE");
		assertThat(itemRows(created.journeyId())).extracting(ItemRow::recommendReason)
				.containsExactly("앞뒤 공백 제거", "가".repeat(500), "첫 값");
	}

	@Test
	@DisplayName("AC-JR-A15 저장 실패(통합): PostgreSQL TEXT 가 받을 수 없는 NUL 문자를 포함한 이유 → FAILED, cause=SAVE_FAILED, event_log 1행, 이유 NULL")
	void saveFailureIsRecordedAsSaveFailed() throws Exception {
		reasonGeneration.release();
		reasonGeneration.respondWith(timeline -> everySlotWith(timeline, "이유\u0000문자"));

		NewJourney created = createFullJourney();

		awaitReasonStatus(created.journeyId(), "FAILED");
		assertSingleFailureEvent(created, "SAVE_FAILED");
		assertNoReasonsStored(created.journeyId());
	}

	// ---- AC-JR-A18 ----

	@Test
	@DisplayName("AC-JR-A18 failReasons(DB): FAILED 와 event_log 1행(타입·user·session·journey·payload 2키)이 남고 기존 추천 이유는 건드리지 않는다")
	void failReasonsMarksFailedAndWritesOneEvent() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		UUID id = fixtures.insertJourneyWithItems(
				JourneySpec.of(owner.userId()).withSessionId(sessionId).withReasonStatus("PENDING"),
				List.of(ItemSpec.standard(1, false).withRecommendReason("기존 이유"), ItemSpec.standard(2, true)));

		journeyService.failReasons(id, owner.userId(), sessionId, ReasonFailureCause.TIMEOUT);

		assertThat(journeyRow(id.toString()).reasonStatus()).isEqualTo("FAILED");
		assertThat(itemRows(id.toString())).extracting(ItemRow::recommendReason).containsExactly("기존 이유", null);
		List<FailureEvent> events = failureEvents(id.toString());
		assertThat(events).hasSize(1);
		assertThat(events.get(0).userId()).isEqualTo(owner.userId());
		assertThat(events.get(0).sessionId()).isEqualTo(sessionId);
		assertThat(events.get(0).journeyId()).isEqualTo(id);
		assertThat(ApiJson.keys(events.get(0).payload())).containsExactlyInAnyOrderElementsOf(FAILURE_PAYLOAD_KEYS);
		assertThat(events.get(0).payload().get("cause").stringValue()).isEqualTo("TIMEOUT");
	}

	@Test
	@DisplayName("AC-JR-A18 Journey 가 없으면 예외 없이 끝나고 event_log 행도 만들지 않는다")
	void failReasonsWritesNothingWhenJourneyIsMissing() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		UUID missing = UUID.randomUUID();
		int before = countRows("event_log");

		assertThatCode(() -> journeyService.failReasons(missing, owner.userId(), sessionId,
				ReasonFailureCause.EXECUTOR_REJECTED)).doesNotThrowAnyException();

		assertThat(failureEventCountByPayload(missing.toString())).isZero();
		assertThat(countRows("event_log")).isEqualTo(before);
	}

	@Test
	@DisplayName("AC-JR-A18 REQUIRES_NEW: 호출자 트랜잭션이 롤백돼도 FAILED 와 event_log 1행은 커밋된다")
	void failReasonsCommitsIndependentlyOfCallerTransaction() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		UUID id = fixtures.insertJourneyWithItems(
				JourneySpec.of(owner.userId()).withSessionId(sessionId).withReasonStatus("PENDING"), 2);
		TransactionTemplate outer = new TransactionTemplate(transactionManager);

		outer.executeWithoutResult(txStatus -> {
			journeyService.failReasons(id, owner.userId(), sessionId, ReasonFailureCause.EXECUTOR_REJECTED);
			txStatus.setRollbackOnly();
		});

		assertThat(journeyRow(id.toString()).reasonStatus()).isEqualTo("FAILED");
		assertThat(failureEvents(id.toString())).hasSize(1);
	}

	// ---- AC-JR-A19 ----

	@Test
	@DisplayName("AC-JR-A19 같은 세션으로 JRN-01 2회(게이트 열림) → 서로 다른 두 Journey 모두 DONE, generate 2회, 실패 행 0")
	void repeatedCreationsAreProcessedIndependently() throws Exception {
		reasonGeneration.release();
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());

		String first = createJourneyData(owner, sessionId).get("journeyId").stringValue();
		String second = createJourneyData(owner, sessionId).get("journeyId").stringValue();

		assertThat(first).isNotEqualTo(second);
		awaitReasonStatus(first, "DONE");
		awaitReasonStatus(second, "DONE");
		assertThat(reasonGeneration.count()).isEqualTo(2);
		assertThat(failureEvents(first)).isEmpty();
		assertThat(failureEvents(second)).isEmpty();
		assertThat(itemRows(first)).extracting(ItemRow::recommendReason).containsExactly("이유-1", "이유-2", "이유-3");
		assertThat(itemRows(second)).extracting(ItemRow::recommendReason).containsExactly("이유-1", "이유-2", "이유-3");
	}

	// ---- AC-JR-D10 ----

	@Test
	@DisplayName("AC-JR-D10 fake 프로필 컨텍스트에 JourneyCreatedEventListener·ReasonGenerationRunner 빈이 각 1개, JourneyEngine·Clock 빈은 1개다")
	void contextHasSingleListenerRunnerEngineAndClock() {
		assertThat(context.getBeansOfType(JourneyCreatedEventListener.class)).hasSize(1);
		assertThat(context.getBeansOfType(ReasonGenerationRunner.class)).hasSize(1);
		assertThat(context.getBeansOfType(JourneyEngine.class)).hasSize(1);
		assertThat(context.getBeansOfType(Clock.class)).hasSize(1);
	}
}
