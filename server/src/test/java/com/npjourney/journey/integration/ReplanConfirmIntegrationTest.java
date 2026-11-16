package com.npjourney.journey.integration;

import static com.npjourney.journey.integration.EditFixtures.spot;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.RelaxationStage;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.integration.JourneyDbFixtures.ItemSpec;
import com.npjourney.journey.integration.JourneyDbFixtures.JourneySpec;
import com.npjourney.journey.replan.ReplanFixtures;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import jakarta.persistence.EntityManagerFactory;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CyclicBarrier;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.hibernate.SessionFactory;
import org.hibernate.stat.Statistics;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.Timeout;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * EDT-06 재계획 확정(통합). 제안 = 확정(AT-02), 응답 = DB, journey_edit_log·이벤트 로그, 새 행 교체와 동결 구간 불변,
 * 헤더 처리, 동시 변경·직렬화, 종료된 Journey, 오류 시 DB 불변, 쿼리 수, 응답시간을 본다. Step E 스텁은 기본 게이트
 * 닫힘이라 확정은 PENDING 에서 끝난다(결과는 ReplanStepEIntegrationTest).
 */
@DisplayName("EDT-06 재계획 확정 (통합: Testcontainers PostgreSQL, Fake 프로필)")
class ReplanConfirmIntegrationTest extends ReplanIntegrationSupport {

	private static final String USER_TEXT = "발이 아파서 좀 쉬고 싶어요";
	private static final String DB_REPLAN = AddedVia.REPLAN.dbValue();

	@Autowired
	private EntityManagerFactory entityManagerFactory;

	private record Prepared(EditCase editCase, Req request) {
	}

	private Prepared prepare(boolean frozen) throws Exception {
		EditCase editCase = frozen ? newFrozenCase() : newFullCase();
		usePool(frozen ? poolWithFrozenPlaces() : richPool());
		return new Prepared(editCase, Req.of(ReplanReason.DELAY).at(frozen ? "11:10" : "09:00"));
	}

	private static GeoPointDto pointOf(JsonNode item) {
		return new GeoPointDto(item.get("lat").doubleValue(), item.get("lng").doubleValue());
	}

	// =====================================================================
	// P3·P4 제안 = 확정
	// =====================================================================

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(value = ReplanReason.class, names = { "REDUCE_WALK", "ADD_REST", "PREFER_TRANSIT", "DELAY", "WEATHER" })
	@DisplayName("AC-RP-P3 같은 Journey·같은 요청의 제안 결과와 확정 결과가 6.0 비교 규칙으로 같다(사유 5종 각각, 동결 구간 있음·없음)")
	void confirmEqualsProposal(ReplanReason reason) throws Exception {
		for (boolean frozen : new boolean[] { false, true }) {
			Prepared prepared = prepare(frozen);
			Req request = prepared.request().withCodes(reason);

			JsonNode proposal = proposed(prepared.editCase(), request);
			JsonNode confirmed = confirmed(prepared.editCase(), request);

			assertConfirmEqualsProposal(proposal, confirmed);
		}
	}

	@Test
	@DisplayName("AC-RP-P3 복합 사유(REDUCE_WALK+ADD_REST+PREFER_TRANSIT+WEATHER)도 제안 = 확정이고 확정 응답의 새 항목은 REPLAN·미완료·이유 null·reasonStatus PENDING 이다")
	void combinedConfirmEqualsProposal() throws Exception {
		Prepared prepared = prepare(true);
		Req request = prepared.request().withCodes(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST,
				ReplanReason.PREFER_TRANSIT, ReplanReason.WEATHER);

		JsonNode proposal = proposed(prepared.editCase(), request);
		JsonNode confirmed = confirmed(prepared.editCase(), request);

		assertConfirmEqualsProposal(proposal, confirmed);
		assertThat(confirmed.get("reasonStatus").stringValue()).isEqualTo("PENDING");
		for (JsonNode item : replannedItems(confirmed.get("items"))) {
			assertThat(item.get("completed").booleanValue()).isFalse();
			assertThat(item.get("recommendReason").isNull()).isTrue();
		}
		for (int index = 0; index < 2; index++) {
			assertThat(confirmed.get("items").get(index).get("recommendReason").stringValue())
					.isEqualTo(spot(index + 1).reasonText());
		}
	}

	@Test
	@DisplayName("AC-RP-P3 텍스트만 보낸 제안의 응답 reasonCodes 를 확정에 보내면 interpretReplan 은 더 불리지 않고(총 1회) 결과가 같다")
	void proposalCodesMakeConfirmationIndependentOfInterpretation() throws Exception {
		Prepared prepared = prepare(true);
		conditionExtraction.script().respondWith(ReplanReason.ADD_REST, ReplanReason.REDUCE_WALK);
		JsonNode proposal = proposed(prepared.editCase(), Req.textOnly(USER_TEXT).at("11:10"));
		conditionExtraction.script().respondWith(ReplanReason.WEATHER);

		String[] codes = codesOf(proposal.get("reasonCodes")).toArray(String[]::new);
		JsonNode confirmed = confirmed(prepared.editCase(), Req.ofNames(codes).withText(USER_TEXT).at("11:10"));

		assertThat(conditionExtraction.script().callCount()).isEqualTo(1);
		assertConfirmEqualsProposal(proposal, confirmed);
		EditLogRow log = editLogs(prepared.editCase().id()).get(0);
		assertThat(log.reasonCodes()).isEqualTo("REDUCE_WALK,ADD_REST");
		assertThat(log.reasonText()).isEqualTo(USER_TEXT);
	}

	@Test
	@DisplayName("AC-RP-P4 확정에 텍스트만 보내면 해석을 다시 1회 부르고 결과가 달라질 수 있다(오류 아님): 제안 ADD_REST → 확정 REDUCE_WALK")
	void confirmWithTextOnlyInterpretsAgain() throws Exception {
		Prepared prepared = prepare(false);
		Req text = Req.textOnly(USER_TEXT).at("09:00");
		conditionExtraction.script().respondWith(ReplanReason.ADD_REST);
		JsonNode proposal = proposed(prepared.editCase(), text);
		conditionExtraction.script().respondWith(ReplanReason.REDUCE_WALK);

		JsonNode confirmed = confirmed(prepared.editCase(), text);

		assertThat(conditionExtraction.script().callCount()).isEqualTo(2);
		assertThat(conditionExtraction.script().calls().get(1).transactionActive()).isFalse();
		assertThat(refIds(confirmed.get("items"))).contains(ReplanFixtures.TRAIL_E_ID);
		assertThat(confirmed.get("items").size()).isGreaterThan(0);
		assertThat(confirmed.get("items")).isNotEqualTo(proposal.get("after"));
		assertThat(editLogs(prepared.editCase().id()).get(0).reasonCodes()).isEqualTo("REDUCE_WALK");
	}

	@Test
	@DisplayName("AC-RP-P5 확정에서도 interpretReplan·CandidateSearch·TravelTimeService 는 트랜잭션 밖에서 정확히 1회씩 불리고, 행 잠금(lockByJourneyId)은 트랜잭션 안에서 1회다")
	void confirmationPortsRunOutsideTransactions() throws Exception {
		Prepared prepared = prepare(true);
		conditionExtraction.script().respondWith(ReplanReason.ADD_REST);
		JourneyPortStubs.RepositoryCalls.clear();

		confirmed(prepared.editCase(), Req.textOnly(USER_TEXT).at("11:10"));

		assertThat(conditionExtraction.script().calls()).hasSize(1);
		assertThat(conditionExtraction.script().calls().get(0).transactionActive()).isFalse();
		assertThat(candidateSearch.log().calls()).hasSize(1);
		assertThat(candidateSearch.log().calls().get(0).transactionActive()).isFalse();
		assertThat(travelTimeService.log().calls()).hasSize(1);
		assertThat(travelTimeService.log().calls().get(0).transactionActive()).isFalse();
		List<JourneyPortStubs.RepositoryCalls.RepoCall> locks = JourneyPortStubs.RepositoryCalls
				.of("JourneyRepository", "lockByJourneyId");
		assertThat(locks).hasSize(1);
		assertThat(locks.get(0).transactionActive()).isTrue();
	}

	// =====================================================================
	// A1 응답 = DB
	// =====================================================================

	@Test
	@DisplayName("AC-RP-A1 응답이 JourneyResponseDto 17키이고 items 의 seqNo 가 1..n 연속, 값이 DB 행과 같으며 이어 GET 이 같은 내용이다(동결 있음·없음)")
	void responseEqualsDatabase() throws Exception {
		for (boolean frozen : new boolean[] { false, true }) {
			Prepared prepared = prepare(frozen);
			String id = prepared.editCase().id();

			JsonNode data = confirmed(prepared.editCase(), prepared.request().withCodes(ReplanReason.ADD_REST));

			assertThat(ApiJson.keys(data)).hasSize(17);
			assertResponseMatchesDatabase(data, id);
			for (int index = 0; index < data.get("items").size(); index++) {
				assertThat(data.get("items").get(index).get("seqNo").intValue()).isEqualTo(index + 1);
			}
			JsonNode fetched = ApiJson.successData(getJourney(prepared.editCase().token(), id), 200);
			for (String key : List.of("items", "timing", "segments", "routeEstimated", "reasonStatus", "mapRoute",
					"origin", "title", "status", "memo")) {
				assertThat(fetched.get(key)).as("GET 의 %s (frozen=%s)", key, frozen).isEqualTo(data.get(key));
			}
			assertAllTimestampsAreKst(data);
		}
	}

	// =====================================================================
	// A2·A4 편집 이력·이벤트
	// =====================================================================

	@Test
	@DisplayName("AC-RP-A2 journey_edit_log 정확히 1행: edit_type=replan, reason_codes=REDUCE_WALK,ADD_REST, reason_text=요청 원문(템플릿 아님), 스냅샷 fromSeqNo=동결 수+1·lat/lng 포함·현재 위치 없음")
	void editLogRowAndSnapshots() throws Exception {
		Prepared prepared = prepare(true);
		EditCase editCase = prepared.editCase();

		JsonNode data = confirmed(editCase,
				Req.ofNames("ADD_REST", "REDUCE_WALK").withText(USER_TEXT).at("11:10"));

		List<EditLogRow> logs = editLogs(editCase.id());
		assertThat(logs).hasSize(1);
		EditLogRow log = logs.get(0);
		assertThat(log.editType()).isEqualTo("replan");
		assertThat(log.reasonCodes()).isEqualTo("REDUCE_WALK,ADD_REST");
		assertThat(log.reasonText()).isEqualTo(USER_TEXT).isNotEqualTo(TEXT_REDUCE_WALK + " " + TEXT_ADD_REST);
		for (JsonNode snapshot : List.of(log.before(), log.after())) {
			assertThat(ApiJson.keys(snapshot)).containsExactlyInAnyOrder("fromSeqNo", "departureTime",
					"originTravelMin", "returnTravelMin", "returnArrivalTime", "items");
			assertThat(snapshot.get("fromSeqNo").intValue()).isEqualTo(3);
			assertThat(snapshot.get("departureTime").stringValue()).endsWith(KST_SUFFIX);
			assertThat(snapshot.get("returnArrivalTime").stringValue()).endsWith(KST_SUFFIX);
			for (JsonNode item : snapshot.get("items")) {
				assertThat(item.has("lat")).isTrue();
				assertThat(item.has("lng")).isTrue();
				assertThat(item.get("seqNo").intValue()).isGreaterThanOrEqualTo(3);
				assertThat(ApiJson.keys(item)).doesNotContain("recommendReason", "memo");
			}
			assertThat(snapshot.toString()).doesNotContain("35.8123").doesNotContain("127.1456");
		}
		assertThat(itemIds(log.before().get("items"))).containsExactly(editCase.itemId(3), editCase.itemId(4),
				editCase.itemId(5));
		assertThat(log.after().get("items").size()).isEqualTo(data.get("items").size() - 2);
		assertThat(log.after().get("items").get(0).get("itemId").longValue())
				.isEqualTo(data.get("items").get(2).get("itemId").longValue());
		assertThat(log.after().get("items").get(0).get("seqNo").intValue()).isEqualTo(3);
	}

	@Test
	@DisplayName("AC-RP-A2 코드만 보내면 reason_text 는 NULL, 텍스트만 보내면 reason_codes 는 해석 결과이고 reason_text 는 원문이다. 전체 재계획의 스냅샷은 fromSeqNo=1 이다")
	void editLogForCodesOnlyAndTextOnly() throws Exception {
		Prepared codesOnly = prepare(false);
		confirmed(codesOnly.editCase(), Req.of(ReplanReason.WEATHER).at("09:00"));
		EditLogRow codesLog = editLogs(codesOnly.editCase().id()).get(0);
		assertThat(codesLog.reasonText()).isNull();
		assertThat(codesLog.reasonCodes()).isEqualTo("WEATHER");
		assertThat(codesLog.before().get("fromSeqNo").intValue()).isEqualTo(1);
		assertThat(codesLog.before().get("items").size()).isEqualTo(5);

		Prepared textOnly = prepare(false);
		conditionExtraction.script().respondWith(ReplanReason.PREFER_TRANSIT, ReplanReason.DELAY);
		confirmed(textOnly.editCase(), Req.textOnly(USER_TEXT).at("09:00"));
		EditLogRow textLog = editLogs(textOnly.editCase().id()).get(0);
		assertThat(textLog.reasonText()).isEqualTo(USER_TEXT);
		assertThat(textLog.reasonCodes()).as("ReplanReason 선언 순서").isEqualTo("PREFER_TRANSIT,DELAY");
	}

	@Test
	@DisplayName("AC-RP-A4 확정은 journey_item_removed 를 남기지 않고(0행) event_log 에 이 Journey 의 행이 없으며 llm_call 도 만들지 않는다")
	void noRemovedEventsForReplacedSegment() throws Exception {
		Prepared prepared = prepare(true);
		String id = prepared.editCase().id();

		confirmed(prepared.editCase(), prepared.request().withCodes(ReplanReason.DELAY));

		assertThat(eventRows(id, "journey_item_removed")).isEmpty();
		assertThat(eventRows(id, "llm_call")).isEmpty();
		assertThat(countEventRows(id)).isZero();
		assertThat(editLogs(id)).hasSize(1);
	}

	// =====================================================================
	// A3 itemId 교체
	// =====================================================================

	@Test
	@DisplayName("AC-RP-A3 남은 구간 행은 모두 삭제되고 새 행(added_via=replan, 새 itemId)이 생기며 동결 항목 id 는 유지된다. 삭제된 항목에 매칭된 사진의 journey_item_id 는 NULL 이다")
	void remainingSegmentIsReplacedWithNewRows() throws Exception {
		Prepared prepared = prepare(true);
		EditCase editCase = prepared.editCase();
		List<ItemRow> before = itemRows(editCase.id());
		for (int seqNo : new int[] { 1, 3, 5 }) {
			jdbc.update("""
					insert into photo (journey_id, journey_item_id, file_url, match_status)
					values (cast(? as uuid), ?, ?, 'manual')
					""", editCase.id(), editCase.itemId(seqNo), "https://example.test/" + seqNo + ".jpg");
		}

		JsonNode data = confirmed(editCase, prepared.request().withCodes(ReplanReason.DELAY));

		List<ItemRow> after = itemRows(editCase.id());
		assertThat(after.subList(0, 2)).extracting(ItemRow::itemId).containsExactly(before.get(0).itemId(),
				before.get(1).itemId());
		List<Long> oldRemaining = List.of(editCase.itemId(3), editCase.itemId(4), editCase.itemId(5));
		assertThat(after).extracting(ItemRow::itemId).doesNotContainAnyElementsOf(oldRemaining);
		assertThat(after.subList(2, after.size())).isNotEmpty().allSatisfy(row -> {
			assertThat(row.addedVia()).isEqualTo(DB_REPLAN);
			assertThat(row.completed()).isFalse();
			assertThat(row.recommendReason()).isNull();
		});
		assertThat(after).extracting(ItemRow::seqNo).containsExactlyElementsOf(
				java.util.stream.IntStream.rangeClosed(1, after.size()).boxed().toList());
		for (long oldId : oldRemaining) {
			assertThat(jdbc.queryForObject("select count(*) from journey_item where item_id = ?", Integer.class, oldId))
					.isZero();
		}
		assertThat(data.get("items").size()).isEqualTo(after.size());
		List<Long> photoItemIds = jdbc.queryForList(
				"select journey_item_id from photo where journey_id = cast(? as uuid) order by file_url", Long.class,
				editCase.id());
		assertThat(photoItemIds).hasSize(3);
		assertThat(photoItemIds.get(0)).as("1번(동결) 사진은 유지").isEqualTo(editCase.itemId(1));
		assertThat(photoItemIds.get(1)).as("3번(삭제) 사진").isNull();
		assertThat(photoItemIds.get(2)).as("5번(삭제) 사진").isNull();
	}

	// =====================================================================
	// F2·F4·F5·F6 동결 구간·헤더
	// =====================================================================

	@Test
	@DisplayName("AC-RP-F2 동결 구간 행은 확정 전후 모든 컬럼이 같고(1번은 updated_at 포함), 연결 항목(2번)은 travel_time_to_next_min·travel_estimated·updated_at 만 바뀐다")
	void frozenRowsAreUntouched() throws Exception {
		Prepared prepared = prepare(true);
		EditCase editCase = prepared.editCase();
		Map<String, Object> firstBefore = rowOf(editCase.itemId(1));
		Map<String, Object> boundaryBefore = rowOf(editCase.itemId(2));

		JsonNode data = confirmed(editCase, prepared.request().withCodes(ReplanReason.ADD_REST));

		assertThat(rowOf(editCase.itemId(1))).isEqualTo(firstBefore);
		Map<String, Object> boundaryAfter = rowOf(editCase.itemId(2));
		for (String column : boundaryBefore.keySet()) {
			if (List.of("travel_time_to_next_min", "travel_estimated", "updated_at").contains(column)) {
				continue;
			}
			assertThat(boundaryAfter.get(column)).as(column).isEqualTo(boundaryBefore.get(column));
		}
		JsonNode boundary = data.get("items").get(1);
		JsonNode firstNew = data.get("items").get(2);
		assertThat(((Number) boundaryAfter.get("travel_time_to_next_min")).intValue())
				.isEqualTo(boundary.get("travelTimeToNextMin").intValue());
		long gap = Duration.between(instantOf(boundary.get("departureTime")), instantOf(firstNew.get("arrivalTime")))
				.toMinutes();
		int leg = fakeLegMin(spot(2).point(), pointOf(firstNew), TransportType.PRIVATE_CAR);
		assertThat(boundary.get("travelTimeToNextMin").intValue()).isEqualTo((int) Math.min(leg, gap));
		assertThat(data.get("items").get(0).get("completed").booleanValue()).isTrue();
		assertThat(data.get("items").get(1).get("completed").booleanValue()).isTrue();
	}

	@Test
	@DisplayName("AC-RP-F4·F5 완료 항목이 없으면 전체 재계획: 이전 행이 모두 교체되고 헤더 departure_time=currentTime(+09:00), origin_travel_min=현재 위치→첫 항목이며 출발지·title·status·memo·transport 는 불변이다 (PLANNING 에서도 200)")
	void fullReplanReplacesEverythingAndUpdatesDeparture() throws Exception {
		Prepared prepared = prepare(false);
		EditCase editCase = prepared.editCase();
		ApiJson.successData(putMemoText(editCase.token(), editCase.id(), "기억할 메모"), 200);
		JourneyRow before = journeyRow(editCase.id());
		List<Long> oldIds = storedItemIds(editCase.id());

		JsonNode data = confirmed(editCase, prepared.request().atIso("2026-10-17T00:30:00Z").withCodes(ReplanReason.DELAY));

		JourneyRow after = journeyRow(editCase.id());
		assertThat(before.status()).isEqualTo(JourneyDbFixtures.STATUS_PLANNING);
		assertThat(storedItemIds(editCase.id())).doesNotContainAnyElementsOf(oldIds);
		assertThat(itemRows(editCase.id())).extracting(ItemRow::addedVia).containsOnly(DB_REPLAN);
		assertThat(after.departureTime().toInstant()).isEqualTo(instantAt("09:30"));
		JsonNode first = data.get("items").get(0);
		assertThat(after.originTravelMin()).isEqualTo(fakeLegMin(CURRENT, pointOf(first), TransportType.PRIVATE_CAR));
		assertThat(after.originName()).isEqualTo(before.originName());
		assertThat(after.originLat()).isEqualTo(before.originLat());
		assertThat(after.originLng()).isEqualTo(before.originLng());
		JsonNode last = data.get("items").get(data.get("items").size() - 1);
		assertThat(after.returnTravelMin())
				.isEqualTo(fakeLegMin(pointOf(last), EditFixtures.ORIGIN, TransportType.PRIVATE_CAR));
		assertThat(after.title()).isEqualTo(before.title());
		assertThat(after.status()).isEqualTo(before.status());
		assertThat(after.memo()).isEqualTo("기억할 메모");
		assertThat(after.transport()).isEqualTo(before.transport());
		assertThat(data.get("timing").get("departureTime").stringValue()).isEqualTo("2026-10-17T09:30:00+09:00");
		assertThat(instantOf(first.get("arrivalTime"))).isEqualTo(
				instantAt("09:30").plusSeconds(60L * after.originTravelMin()));
		EditLogRow log = editLogs(editCase.id()).get(0);
		assertThat(log.before().get("fromSeqNo").intValue()).isEqualTo(1);
		assertThat(log.before().get("departureTime").stringValue()).isNotEqualTo(log.after().get("departureTime").stringValue());
	}

	@Test
	@DisplayName("AC-RP-F6·A9 동결 구간이 있으면 departure_time·origin_travel_*·출발지·title·status·memo·region·transport·start_date 가 불변이고 return_travel_*·returnArrivalTime 이 갱신된다")
	void frozenReplanKeepsDepartureAndUpdatesReturn() throws Exception {
		EditCase editCase = newReplanCase(EditFixtures.scenario().completed(1, 2).status(JourneyStatus.IN_PROGRESS));
		usePool(poolWithFrozenPlaces());
		ApiJson.successData(putMemoText(editCase.token(), editCase.id(), "기억할 메모"), 200);
		JourneyRow before = journeyRow(editCase.id());

		JsonNode data = confirmed(editCase, Req.of(ReplanReason.DELAY).at("11:10"));

		JourneyRow after = journeyRow(editCase.id());
		assertThat(after.departureTime().toInstant()).isEqualTo(before.departureTime().toInstant());
		assertThat(after.originTravelMin()).isEqualTo(before.originTravelMin());
		assertThat(after.originTravelEstimated()).isEqualTo(before.originTravelEstimated());
		assertThat(after.originName()).isEqualTo(before.originName());
		assertThat(after.originLat()).isEqualTo(before.originLat());
		assertThat(after.originLng()).isEqualTo(before.originLng());
		assertThat(after.title()).isEqualTo(before.title());
		assertThat(after.status()).isEqualTo(JourneyDbFixtures.STATUS_IN_PROGRESS);
		assertThat(after.memo()).isEqualTo("기억할 메모");
		assertThat(after.region()).isEqualTo(before.region());
		assertThat(after.transport()).isEqualTo(before.transport());
		assertThat(after.startDate()).isEqualTo(before.startDate());
		assertThat(after.userId()).isEqualTo(before.userId());
		assertThat(after.sessionId()).isEqualTo(before.sessionId());
		JsonNode last = data.get("items").get(data.get("items").size() - 1);
		assertThat(after.returnTravelMin())
				.isEqualTo(fakeLegMin(pointOf(last), EditFixtures.ORIGIN, TransportType.PRIVATE_CAR));
		assertThat(after.returnTravelEstimated()).isTrue();
		assertThat(instantOf(data.get("timing").get("returnArrivalTime"))).isEqualTo(
				instantOf(last.get("departureTime")).plusSeconds(60L * after.returnTravelMin()));
		assertThat(data.get("reasonStatus").stringValue()).isEqualTo("PENDING");
	}

	// =====================================================================
	// A5 동시 변경 · A8 직렬화 · A6 종료
	// =====================================================================

	@Test
	@DisplayName("AC-RP-A5 계산(읽기) 뒤 쓰기 전에 다른 요청이 완료를 토글하면 409 EDIT_CONFLICT(규범 메시지)이고 항목 교체·edit_log·이벤트·Step E 가 모두 0이다")
	void concurrentCompletionToggleIsConflict() throws Exception {
		Prepared prepared = prepare(true);
		EditCase editCase = prepared.editCase();
		List<PlaceCandidateDto> pool = poolWithFrozenPlaces();
		candidateSearch.respondWith(condition -> {
			jdbc.update("update journey_item set is_completed = true where item_id = ?", editCase.itemId(5));
			return new CandidateSetDto(pool, RelaxationStage.ALL_CONDITIONS, List.of());
		});

		MvcResult result = confirm(editCase, prepared.request().withCodes(ReplanReason.DELAY));

		JsonNode error = ApiJson.error(result, ErrorCode.EDIT_CONFLICT);
		assertThat(error.get("message").stringValue()).isEqualTo(MSG_CONFLICT);
		assertThat(storedItemIds(editCase.id())).containsExactly(editCase.itemId(1), editCase.itemId(2),
				editCase.itemId(3), editCase.itemId(4), editCase.itemId(5));
		assertThat(itemRows(editCase.id())).extracting(ItemRow::addedVia).doesNotContain(DB_REPLAN);
		assertThat(editLogs(editCase.id())).isEmpty();
		assertThat(countEventRows(editCase.id())).isZero();
		assertThat(journeyRow(editCase.id()).reasonStatus()).isEqualTo("DONE");
		assertThat(reasonGeneration.count()).isZero();
	}

	@Test
	@DisplayName("AC-RP-A5 계산 뒤 쓰기 전에 항목이 삭제·재번호되어도(다른 편집 모사) 409 EDIT_CONFLICT 이고 DB 가 바뀌지 않는다")
	void concurrentItemChangeIsConflict() throws Exception {
		Prepared prepared = prepare(false);
		EditCase editCase = prepared.editCase();
		List<PlaceCandidateDto> pool = richPool();
		candidateSearch.respondWith(condition -> {
			jdbc.update("delete from journey_item where item_id = ?", editCase.itemId(5));
			return new CandidateSetDto(pool, RelaxationStage.ALL_CONDITIONS, List.of());
		});

		MvcResult result = confirm(editCase, prepared.request().withCodes(ReplanReason.DELAY));

		ApiJson.error(result, ErrorCode.EDIT_CONFLICT);
		assertThat(storedItemIds(editCase.id())).containsExactly(editCase.itemId(1), editCase.itemId(2),
				editCase.itemId(3), editCase.itemId(4));
		assertThat(editLogs(editCase.id())).isEmpty();
		assertThat(journeyRow(editCase.id()).departureTime().toInstant()).isEqualTo(EditFixtures.DEPARTURE.toInstant());
	}

	@Test
	@DisplayName("AC-RP-A8 같은 Journey 에 두 확정이 동시에(둘 다 읽은 뒤) 오면 하나만 200 이고 다른 하나는 409 EDIT_CONFLICT 이며 journey_edit_log 는 1행이다")
	void concurrentConfirmsAreSerialized() throws Exception {
		Prepared prepared = prepare(true);
		EditCase editCase = prepared.editCase();
		List<PlaceCandidateDto> pool = poolWithFrozenPlaces();
		CyclicBarrier bothHaveRead = new CyclicBarrier(2);
		candidateSearch.respondWith(condition -> {
			try {
				bothHaveRead.await(10, TimeUnit.SECONDS);
			}
			catch (Exception e) {
				throw new IllegalStateException("두 요청이 같은 지점에서 만나지 못했다.", e);
			}
			return new CandidateSetDto(pool, RelaxationStage.ALL_CONDITIONS, List.of());
		});
		ExecutorService executor = Executors.newFixedThreadPool(2);
		try {
			String body = prepared.request().withCodes(ReplanReason.DELAY).json();
			Future<MvcResult> first = executor.submit(() -> callConfirm(editCase.token(), editCase.id(), body));
			Future<MvcResult> second = executor.submit(() -> callConfirm(editCase.token(), editCase.id(), body));

			List<MvcResult> results = List.of(first.get(30, TimeUnit.SECONDS), second.get(30, TimeUnit.SECONDS));

			List<Integer> statuses = results.stream().map(result -> result.getResponse().getStatus()).sorted().toList();
			assertThat(statuses).containsExactly(200, 409);
			MvcResult conflict = results.stream().filter(result -> result.getResponse().getStatus() == 409).findFirst()
					.orElseThrow();
			JsonNode error = ApiJson.error(conflict, ErrorCode.EDIT_CONFLICT);
			assertThat(error.get("message").stringValue()).isEqualTo(MSG_CONFLICT);
		}
		finally {
			executor.shutdownNow();
		}
		assertThat(editLogs(editCase.id())).hasSize(1);
		assertThat(itemRows(editCase.id()).subList(2, itemRows(editCase.id()).size()))
				.extracting(ItemRow::addedVia).containsOnly(DB_REPLAN);
	}

	@Test
	@DisplayName("AC-RP-A6 COMPLETED 면 확정도 409 INVALID_STATUS_TRANSITION(규범 메시지)이고 DB 불변·LLM 0회, PLANNING(전체 재계획)·IN_PROGRESS(동결)는 200 이다")
	void closedJourneyCannotBeConfirmed() throws Exception {
		EditCase closed = newReplanCase(EditFixtures.scenario().status(JourneyStatus.COMPLETED).completed(1, 2));
		EditCase planning = newReplanCase(EditFixtures.scenario().status(JourneyStatus.PLANNING));
		EditCase inProgress = newReplanCase(EditFixtures.scenario().status(JourneyStatus.IN_PROGRESS).completed(1, 2));
		usePool(poolWithFrozenPlaces());
		String closedState = stateOf(closed.id());
		conditionExtraction.script().respondWith(ReplanReason.ADD_REST);

		MvcResult rejected = confirm(closed, Req.textOnly(USER_TEXT).at("11:10"));

		assertRejectedWithoutChange(rejected, closed, closedState, ErrorCode.INVALID_STATUS_TRANSITION, MSG_CLOSED);
		assertNoPortCalls();
		usePool(richPool());
		assertThat(confirmed(planning, Req.of(ReplanReason.DELAY).at("09:00")).get("items").size()).isGreaterThan(0);
		usePool(poolWithFrozenPlaces());
		assertThat(confirmed(inProgress, Req.of(ReplanReason.DELAY).at("11:10")).get("items").size())
				.isGreaterThan(2);
	}

	// =====================================================================
	// 오류 시 DB 불변
	// =====================================================================

	@Test
	@DisplayName("AC-RP-K1·K3·K7·P8·F7 확정이 후보 0건·마감 초과·이동시간 502·LLM 502·동결보다 이른 시각으로 거절되면 DB(항목·헤더·edit_log·event_log)가 그대로이고 Step E 는 시작되지 않는다")
	void rejectedConfirmationsDoNotWrite() throws Exception {
		Prepared prepared = prepare(true);
		EditCase editCase = prepared.editCase();
		String state = stateOf(editCase.id());

		usePool(List.of());
		assertRejectedWithoutChange(confirm(editCase, prepared.request()), editCase, state, ErrorCode.INVALID_REQUEST,
				MSG_NO_CANDIDATE);

		usePool(poolWithFrozenPlaces());
		assertRejectedWithoutChange(confirm(editCase, prepared.request().at("17:50")), editCase, state,
				ErrorCode.INVALID_REQUEST, MSG_NO_FIT);

		assertRejectedWithoutChange(confirm(editCase, prepared.request().at("10:00")), editCase, state,
				ErrorCode.INVALID_REQUEST, MSG_BEFORE_FROZEN);

		travelTimeService.failWith(new BusinessException(ErrorCode.ROUTE_CALL_FAILED));
		assertRejectedWithoutChange(confirm(editCase, prepared.request()), editCase, state,
				ErrorCode.ROUTE_CALL_FAILED, null);
		travelTimeService.reset();

		conditionExtraction.script().failWith(new BusinessException(ErrorCode.LLM_CALL_FAILED));
		assertRejectedWithoutChange(confirm(editCase, Req.textOnly(USER_TEXT).at("11:10")), editCase, state,
				ErrorCode.LLM_CALL_FAILED, null);

		assertThat(editLogs(editCase.id())).isEmpty();
		assertThat(reasonGeneration.count()).isZero();
	}

	// =====================================================================
	// T2 UTC 저장 · A11 쿼리 수 · Q1 응답시간
	// =====================================================================

	@Test
	@DisplayName("AC-RP-T2 DB 에 UTC 로 저장된 Journey 를 확정하면 응답·GET 이 +09:00 이고 동결 항목(1번)의 시각은 저장된 순간과 같다")
	void utcStoredJourneyIsServedInSeoulOffsetAfterConfirm() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), plainSession());
		UUID journeyId = fixtures.insertJourneyWithItems(JourneySpec.of(owner.userId()).withSessionId(sessionId),
				List.of(ItemSpec.standard(1, false).withCompleted(true), ItemSpec.standard(2, false),
						ItemSpec.standard(3, true)));
		usePool(freshPool());
		List<ItemRow> stored = itemRows(journeyId.toString());

		JsonNode data = ApiJson.successData(
				callConfirm(owner.token(), journeyId.toString(), Req.of(ReplanReason.DELAY).at("10:30").json()), 200);
		JsonNode fetched = ApiJson.successData(getJourney(owner.token(), journeyId.toString()), 200);

		assertAllTimestampsAreKst(data);
		assertAllTimestampsAreKst(fetched);
		assertThat(instantOf(data.get("items").get(0).get("arrivalTime")))
				.isEqualTo(stored.get(0).arrivalTime().toInstant());
		assertThat(instantOf(data.get("items").get(0).get("departureTime")))
				.isEqualTo(stored.get(0).departureTime().toInstant());
		assertThat(instantOf(fetched.get("timing").get("departureTime")))
				.isEqualTo(JourneyDbFixtures.DEPARTURE_UTC.toInstant());
		assertThat(data.get("items").size()).isGreaterThan(1);
		assertThat(fetched.get("items")).isEqualTo(data.get("items"));
	}

	/** 한 호출이 만든 prepared statement 수에서 INSERT·UPDATE·DELETE 엔티티 수를 뺀 값(SELECT 에 해당). */
	private long measureSelectStatements(ThrowingRunnable action) throws Exception {
		Statistics statistics = entityManagerFactory.unwrap(SessionFactory.class).getStatistics();
		statistics.setStatisticsEnabled(true);
		statistics.clear();
		action.run();
		long writes = statistics.getEntityInsertCount() + statistics.getEntityUpdateCount()
				+ statistics.getEntityDeleteCount();
		return statistics.getPrepareStatementCount() - writes;
	}

	@FunctionalInterface
	private interface ThrowingRunnable {

		void run() throws Exception;
	}

	@Test
	@DisplayName("AC-RP-A11 항목 2개 Journey 와 8개 Journey 에서 같은 형태(1번 동결)의 확정이 만드는 SELECT 에 해당하는 statement 수와 지연 컬렉션 로딩 수가 같다")
	void statementCountIsIndependentOfItemCount() throws Exception {
		EditCase warmUp = newReplanCase(EditFixtures.scenario().completed(1));
		usePool(freshPool());
		confirmed(warmUp, Req.of(ReplanReason.DELAY).at("10:00"));
		EditCase small = newReplanCase(EditFixtures.scenario().spots(1, 2).completed(1));
		EditCase large = newReplanCase(EditFixtures.scenario().spots(1, 2, 3, 4, 5, 6, 7, 8).completed(1));
		usePool(freshPool());

		long smallSelects = measureSelectStatements(() -> confirmed(small, Req.of(ReplanReason.DELAY).at("10:00")));
		long smallLazyFetches = queries.collectionFetchCount();
		long largeSelects = measureSelectStatements(() -> confirmed(large, Req.of(ReplanReason.DELAY).at("10:00")));
		long largeLazyFetches = queries.collectionFetchCount();

		assertThat(largeSelects).as("항목 수와 무관한 쿼리 수(small=%d, large=%d)", smallSelects, largeSelects)
				.isEqualTo(smallSelects);
		assertThat(largeLazyFetches).as("지연 컬렉션 로딩 수도 항목 수와 무관").isEqualTo(smallLazyFetches);
		assertThat(smallLazyFetches).isLessThanOrEqualTo(1);
	}

	@Test
	@Timeout(10)
	@DisplayName("AC-RP-Q1 Fake 포트 환경에서 동결 구간이 있는 복합 사유 확정이 10초 이내에 끝난다")
	void frozenConfirmationFinishesWithinTenSeconds() throws Exception {
		Prepared prepared = prepare(true);

		JsonNode data = confirmed(prepared.editCase(), prepared.request().withCodes(ReplanReason.REDUCE_WALK,
				ReplanReason.ADD_REST, ReplanReason.PREFER_TRANSIT));

		assertThat(data.get("items").size()).isGreaterThan(2);
	}

	@Test
	@Timeout(10)
	@DisplayName("AC-RP-Q1 Fake 포트 환경에서 전체 재계획(자유 텍스트) 확정이 10초 이내에 끝난다")
	void fullConfirmationFinishesWithinTenSeconds() throws Exception {
		Prepared prepared = prepare(false);
		conditionExtraction.script().respondWith(ReplanReason.WEATHER);

		JsonNode data = confirmed(prepared.editCase(), Req.textOnly(USER_TEXT).at("09:00"));

		assertThat(data.get("items").size()).isGreaterThan(0);
	}

	// =====================================================================
	// 도우미
	// =====================================================================

	/** journey_item 한 행의 모든 컬럼. */
	private Map<String, Object> rowOf(long itemId) {
		List<Map<String, Object>> rows = new ArrayList<>(
				jdbc.queryForList("select * from journey_item where item_id = ?", itemId));
		assertThat(rows).hasSize(1);
		return rows.get(0);
	}
}
