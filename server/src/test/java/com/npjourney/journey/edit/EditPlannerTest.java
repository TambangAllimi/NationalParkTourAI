package com.npjourney.journey.edit;

import static com.npjourney.journey.integration.EditFixtures.ORIGIN;
import static com.npjourney.journey.integration.EditFixtures.spot;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.EditOperationType;
import com.npjourney.common.enums.EditType;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.JourneyEditBase;
import com.npjourney.journey.dto.JourneyEditOperationDto;
import com.npjourney.journey.dto.JourneyItemAddRequestDto;
import com.npjourney.journey.dto.JourneyItemReorderRequestDto;
import com.npjourney.journey.dto.JourneyItemReplaceRequestDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneyTimingDto;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.entity.JourneyItem;
import com.npjourney.journey.integration.EditFixtures;
import com.npjourney.journey.integration.EditFixtures.EditScenario;
import com.npjourney.journey.integration.EditFixtures.Row;
import com.npjourney.journey.integration.EditFixtures.Spot;
import com.npjourney.journey.integration.ScriptablePlaceResolver;
import com.npjourney.journey.integration.ScriptableTravelTimeService;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.engine.JourneyEngine;
import com.npjourney.pipeline.engine.StayTimePolicy;
import com.npjourney.pipeline.engine.StayTimeProperties;
import com.npjourney.pipeline.orchestration.OrchestrationFixtures;
import com.npjourney.pipeline.port.RatingWeightProvider;
import com.npjourney.session.entity.SessionCondition;
import java.lang.reflect.Field;
import java.time.Duration;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * EditPlanner.plan: 미리보기와 적용이 공유하는 유일한 계산 함수(AC-ED-O·C·R·T·P4). 포트는 스크립트 가능한 스텁이다.
 * 기대값은 "변경 결과의 장소 목록을 처음부터 계산한 시나리오"(EditFixtures)와 비교한다: 변경 앞 구간은 저장된 시각을
 * 그대로 두고 같은 규칙으로 이어 붙이므로 둘이 같아야 한다.
 */
@DisplayName("EditPlanner (AC-ED-O·C·R·T, Spring 없음: PlaceResolver·TravelTimeService 스텁)")
class EditPlannerTest {

	private final ScriptablePlaceResolver resolver = ScriptablePlaceResolver.withSpots();
	private final ScriptableTravelTimeService travel = ScriptableTravelTimeService.scenario();
	private final StayTimePolicy stayTimePolicy = new StayTimePolicy(StayTimeProperties.defaults());
	private final EditPlanner planner = new EditPlanner(resolver, travel, stayTimePolicy);

	// ---- 도우미 ----

	private static JourneyEditOperationDto remove(long itemId) {
		return new JourneyEditOperationDto(EditOperationType.REMOVE, itemId, null, null, null);
	}

	private static JourneyEditOperationDto replace(long itemId, Spot with) {
		return new JourneyEditOperationDto(EditOperationType.REPLACE, itemId, null,
				new JourneyItemReplaceRequestDto(with.placeType(), with.placeRefId()), null);
	}

	private static JourneyEditOperationDto reorder(Long... ids) {
		return new JourneyEditOperationDto(EditOperationType.REORDER, null, null, null,
				new JourneyItemReorderRequestDto(Arrays.asList(ids)));
	}

	private static JourneyEditOperationDto add(Spot spot, int afterSeqNo) {
		return new JourneyEditOperationDto(EditOperationType.ADD, null,
				new JourneyItemAddRequestDto(spot.placeType(), spot.placeRefId(), afterSeqNo), null, null);
	}

	private static JourneyEditOperationDto addPlace(PlaceCandidateDto place, int afterSeqNo) {
		return new JourneyEditOperationDto(EditOperationType.ADD, null,
				new JourneyItemAddRequestDto(place.placeType(), place.placeRefId(), afterSeqNo), null, null);
	}

	private EditPlan plan(EditScenario scenario, SessionCondition session, JourneyEditOperationDto... operations) {
		return planner.plan(scenario.base(), session, Arrays.asList(operations));
	}

	private EditPlan plan(EditScenario scenario, JourneyEditOperationDto... operations) {
		return plan(scenario, null, operations);
	}

	private static void assertSameInstant(OffsetDateTime actual, OffsetDateTime expected, String what) {
		assertThat(actual).as(what).isNotNull();
		assertThat(actual.toInstant()).as(what).isEqualTo(expected.toInstant());
	}

	/** plan 의 일정·타이밍이 처음부터 계산한 expected 시나리오와 같다. */
	private static void assertMatchesFresh(EditPlan plan, EditScenario expected) {
		assertThat(plan.items()).hasSize(expected.rows().size());
		for (int index = 0; index < plan.items().size(); index++) {
			WorkingItem item = plan.items().get(index);
			Row row = expected.row(index + 1);
			String at = "items[" + index + "] ";
			assertThat(item.placeRefId()).as(at + "placeRefId").isEqualTo(row.spot().placeRefId());
			assertSameInstant(item.arrivalTime(), row.arrival(), at + "arrival");
			assertSameInstant(item.departureTime(), row.departure(), at + "departure");
			assertThat(item.durationMin()).as(at + "durationMin").isEqualTo(row.stayMin());
			assertThat(item.travelTimeToNextMin()).as(at + "travelTimeToNextMin").isEqualTo(row.travelToNextMin());
			assertThat(item.travelEstimated()).as(at + "travelEstimated").isEqualTo(row.travelEstimated());
			assertThat(item.completed()).as(at + "completed").isEqualTo(row.completed());
		}
		JourneyTimingDto after = plan.after();
		assertSameInstant(after.departureTime(), expected.departure(), "after.departureTime");
		assertThat(after.originTravelMin()).as("after.originTravelMin").isEqualTo(expected.originTravelMin());
		assertThat(after.originTravelEstimated()).as("after.originTravelEstimated")
				.isEqualTo(expected.originTravelEstimated());
		assertThat(after.returnTravelMin()).as("after.returnTravelMin").isEqualTo(expected.returnTravelMin());
		assertThat(after.returnTravelEstimated()).as("after.returnTravelEstimated")
				.isEqualTo(expected.returnTravelEstimated());
		assertSameInstant(after.returnArrivalTime(), expected.returnArrival(), "after.returnArrivalTime");
	}

	/** 인접 쌍마다 arrival(n+1) - departure(n) - travelTimeToNextMin(n) == restMin, 첫 방문·귀가 앞에는 휴식이 없다. */
	private static void assertRestRelation(EditPlan plan, int restMin) {
		List<WorkingItem> items = plan.items();
		for (int index = 0; index + 1 < items.size(); index++) {
			WorkingItem current = items.get(index);
			WorkingItem next = items.get(index + 1);
			long gap = Duration.between(current.departureTime(), next.arrivalTime()).toMinutes()
					- current.travelTimeToNextMin();
			assertThat(gap).as("쌍 (%d,%d) 의 휴식", index + 1, index + 2).isEqualTo(restMin);
		}
		assertThat(Duration.between(plan.after().departureTime(), items.get(0).arrivalTime()).toMinutes())
				.as("첫 방문 앞에는 휴식이 없다").isEqualTo((long) plan.after().originTravelMin());
		WorkingItem last = items.get(items.size() - 1);
		assertThat(Duration.between(last.departureTime(), plan.after().returnArrivalTime()).toMinutes())
				.as("귀가 구간 앞에는 휴식이 없다").isEqualTo((long) plan.after().returnTravelMin());
	}

	private static SessionCondition sessionWith(RestLevel restLevel, LocalTime availableEnd) {
		return OrchestrationFixtures.session().restLevel(restLevel)
				.times(LocalTime.of(8, 0), availableEnd).build();
	}

	/** 저장 시각에서 timing 만 비운 사본(출발·귀가 정보 없음). */
	private static JourneyEditBase withoutTiming(JourneyEditBase base) {
		JourneyResponseDto journey = base.journey();
		JourneyResponseDto stripped = new JourneyResponseDto(journey.journeyId(), journey.title(), journey.region(),
				journey.status(), journey.durationType(), journey.transport(), journey.startDate(), journey.items(),
				null, null, journey.segments(), journey.routeEstimated(), journey.reasonStatus(), journey.memo(),
				journey.mapRoute(), journey.createdAt(), journey.updatedAt());
		return new JourneyEditBase(stripped, base.sessionId());
	}

	// ---- O1·O2·O3·O4·O5: 연산 결과 시각 ----

	@Test
	@DisplayName("AC-ED-O1 REMOVE 3번: 4개·앞 항목 시각 불변·뒤 항목이 당겨진다(처음부터 계산한 [1,2,4,5] 와 같다)")
	void removeMiddleShiftsLaterItems() {
		EditScenario scenario = EditFixtures.scenario().build();

		EditPlan plan = plan(scenario, remove(scenario.itemId(3)));

		assertMatchesFresh(plan, EditFixtures.scenario().spots(1, 2, 4, 5).build());
		assertThat(plan.items()).extracting(WorkingItem::key).containsExactly(101L, 102L, 104L, 105L);
		assertThat(plan.items().get(0).arrivalTime()).isEqualTo(scenario.row(1).arrival());
		assertThat(plan.items().get(1).departureTime()).isEqualTo(scenario.row(2).departure());
		assertThat(plan.firstChangedIndex()).isEqualTo(2);
		assertThat(plan.unchanged()).isFalse();
		assertThat(plan.removedByRemoveOp()).containsExactly(103L);
	}

	@Test
	@DisplayName("AC-ED-O2 REPLACE 2번: 같은 위치에 새 장소, 체류는 StayTimePolicy 값, 뒤 항목은 저장된 체류로 이어 붙는다")
	void replaceUsesPolicyStayAndKeepsOthers() {
		EditScenario scenario = EditFixtures.scenario().build();

		EditPlan plan = plan(scenario, replace(scenario.itemId(2), spot(6)));

		assertMatchesFresh(plan, EditFixtures.scenario().spots(1, 6, 3, 4, 5).build());
		WorkingItem replaced = plan.items().get(1);
		assertThat(replaced.kind()).isEqualTo(WorkingItem.Kind.REPLACED);
		assertThat(replaced.key()).isEqualTo(102L);
		assertThat(replaced.durationMin()).isEqualTo(spot(6).stayMin());
		assertThat(plan.firstChangedIndex()).isEqualTo(1);
		assertThat(plan.removedByRemoveOp()).as("REPLACE 로 사라진 행은 REMOVE 이벤트 대상이 아니다").isEmpty();
	}

	@Test
	@DisplayName("AC-ED-O3 REORDER: 요청한 순서 그대로 시각을 배정한다(재정렬 없음, 처음부터 계산한 [1,2,4,3,5] 와 같다)")
	void reorderKeepsRequestedOrder() {
		EditScenario scenario = EditFixtures.scenario().build();

		EditPlan plan = plan(scenario, reorder(101L, 102L, 104L, 103L, 105L));

		assertMatchesFresh(plan, EditFixtures.scenario().spots(1, 2, 4, 3, 5).build());
		assertThat(plan.items()).extracting(WorkingItem::key).containsExactly(101L, 102L, 104L, 103L, 105L);
		assertThat(plan.firstChangedIndex()).isEqualTo(2);
	}

	@Test
	@DisplayName("AC-ED-O4 ADD: afterSeqNo=0 은 맨 앞(출발 이동 갱신), 중간·맨 뒤는 그 뒤에 들어가고 체류는 정책 값이다")
	void addPositions() {
		EditScenario scenario = EditFixtures.scenario().build();

		EditPlan atFront = plan(scenario, add(spot(6), 0));
		EditPlan inMiddle = plan(scenario, add(spot(6), 2));
		EditPlan atEnd = plan(scenario, add(spot(6), 5));

		assertMatchesFresh(atFront, EditFixtures.scenario().spots(6, 1, 2, 3, 4, 5).build());
		assertMatchesFresh(inMiddle, EditFixtures.scenario().spots(1, 2, 6, 3, 4, 5).build());
		assertMatchesFresh(atEnd, EditFixtures.scenario().spots(1, 2, 3, 4, 5, 6).build());
		assertThat(atFront.firstChangedIndex()).isZero();
		assertThat(inMiddle.firstChangedIndex()).isEqualTo(2);
		assertThat(atEnd.firstChangedIndex()).isEqualTo(5);
		assertThat(atEnd.items().get(5).kind()).isEqualTo(WorkingItem.Kind.ADDED);
		assertThat(atEnd.items().get(5).durationMin()).isEqualTo(spot(6).stayMin());
		assertThat(atEnd.items().get(5).key()).isNull();
	}

	@Test
	@DisplayName("AC-ED-O5 [REMOVE 1번, ADD after=1] 은 REMOVE 적용 후 목록 기준이라 [2,6,3,4,5] 이고 편집 유형은 MANUAL_EDIT 이다")
	void operationOrderIsReflectedInSchedule() {
		EditScenario scenario = EditFixtures.scenario().build();

		EditPlan removeThenAdd = plan(scenario, remove(scenario.itemId(1)), add(spot(6), 1));
		EditPlan addThenRemove = plan(scenario, add(spot(6), 1), remove(scenario.itemId(1)));

		assertMatchesFresh(removeThenAdd, EditFixtures.scenario().spots(2, 6, 3, 4, 5).build());
		assertMatchesFresh(addThenRemove, EditFixtures.scenario().spots(6, 2, 3, 4, 5).build());
		assertThat(removeThenAdd.editType()).isEqualTo(EditType.MANUAL_EDIT);
		assertThat(removeThenAdd.removedByRemoveOp()).containsExactly(101L);
	}

	@Test
	@DisplayName("편집 유형: 모든 연산이 ADD 면 LOCAL_ADD, REMOVE·REPLACE·REORDER 가 하나라도 있으면 MANUAL_EDIT")
	void editTypeFollowsOperations() {
		EditScenario scenario = EditFixtures.scenario().build();

		assertThat(plan(scenario, add(spot(6), 5), add(spot(7), 6)).editType()).isEqualTo(EditType.LOCAL_ADD);
		assertThat(plan(scenario, add(spot(6), 5), remove(101L)).editType()).isEqualTo(EditType.MANUAL_EDIT);
		assertThat(plan(scenario, replace(101L, spot(6))).editType()).isEqualTo(EditType.MANUAL_EDIT);
		assertThat(plan(scenario, reorder(105L, 104L, 103L, 102L, 101L)).editType())
				.isEqualTo(EditType.MANUAL_EDIT);
	}

	@Test
	@DisplayName("REMOVE 연산으로 사라진 itemId 는 연산 순서대로 담긴다(REMOVE 2건 → 2개)")
	void removedItemIdsKeepOperationOrder() {
		EditScenario scenario = EditFixtures.scenario().build();

		EditPlan plan = plan(scenario, remove(104L), remove(102L));

		assertThat(plan.removedByRemoveOp()).containsExactly(104L, 102L);
		assertMatchesFresh(plan, EditFixtures.scenario().spots(1, 3, 5).build());
	}

	// ---- O11 ----

	@Test
	@DisplayName("AC-ED-O11 모든 항목을 REMOVE 하면 400 '일정에는 최소 1곳의 장소가 있어야 합니다.'")
	void removingEverythingIsRejected() {
		EditScenario scenario = EditFixtures.scenario().build();

		assertThatThrownBy(() -> plan(scenario, remove(101L), remove(102L), remove(103L), remove(104L),
				remove(105L))).isInstanceOfSatisfying(BusinessException.class, error -> {
					assertThat(error.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST);
					assertThat(error.getMessage()).isEqualTo("일정에는 최소 1곳의 장소가 있어야 합니다.");
				});
		assertThat(travel.callCount()).as("결과가 비면 이동시간을 묻지 않는다").isZero();
	}

	// ---- O12 ----

	@Test
	@DisplayName("AC-ED-O12 현재와 같은 순서의 REORDER: unchanged, 시각·순서 불변, deltaReturnMin=0, TravelTimeService 호출 0")
	void sameOrderIsUnchanged() {
		EditScenario scenario = EditFixtures.scenario().restMin(15).build();

		EditPlan plan = plan(scenario, reorder(101L, 102L, 103L, 104L, 105L));

		assertThat(plan.unchanged()).isTrue();
		assertThat(plan.deltaReturnMin()).isZero();
		assertThat(plan.firstChangedIndex()).isEqualTo(5);
		assertThat(travel.callCount()).isZero();
		assertThat(resolver.callCount()).isZero();
		assertMatchesFresh(plan, scenario);
		assertThat(plan.after()).isEqualTo(plan.before());
		assertThat(plan.overAvailableTime()).isFalse();
	}

	// ---- O13 ----

	@Test
	@DisplayName("AC-ED-O13 마지막 항목 제거: 귀가 구간이 새 마지막 항목 기준, 첫 항목 제거: 출발→첫 구간이 새 첫 항목 기준")
	void removingEndsRecomputesEndLegs() {
		EditScenario scenario = EditFixtures.scenario().build();

		EditPlan removeLast = plan(scenario, remove(105L));
		EditPlan removeFirst = plan(scenario, remove(101L));

		assertMatchesFresh(removeLast, EditFixtures.scenario().spots(1, 2, 3, 4).build());
		assertThat(removeLast.after().returnTravelMin())
				.isEqualTo(EditFixtures.returnLeg(spot(4)).durationMin());
		assertThat(removeLast.items().get(3).travelTimeToNextMin()).isNull();
		assertThat(removeLast.items().get(3).travelEstimated()).isFalse();
		assertMatchesFresh(removeFirst, EditFixtures.scenario().spots(2, 3, 4, 5).build());
		assertThat(removeFirst.after().originTravelMin())
				.isEqualTo(EditFixtures.originLeg(spot(2)).durationMin());
		assertThat(removeFirst.after().originTravelEstimated())
				.isEqualTo(EditFixtures.originLeg(spot(2)).estimated());
		assertThat(removeFirst.firstChangedIndex()).isZero();
	}

	// ---- C2·C5·C6·C8 ----

	@Test
	@DisplayName("AC-ED-C2 1·2번 완료 상태에서 4번 REMOVE: 1·2번은 모든 값이 저장 그대로, 이후는 이동+휴식으로 이어진다")
	void frozenPrefixStaysIntact() {
		EditScenario scenario = EditFixtures.scenario().restMin(20).completed(1, 2).build();

		EditPlan plan = plan(scenario, remove(scenario.itemId(4)));

		assertMatchesFresh(plan, EditFixtures.scenario().spots(1, 2, 3, 5).restMin(20).completed(1, 2).build());
		for (int index = 0; index < 2; index++) {
			Row stored = scenario.row(index + 1);
			WorkingItem item = plan.items().get(index);
			assertThat(item.arrivalTime()).isEqualTo(stored.arrival());
			assertThat(item.departureTime()).isEqualTo(stored.departure());
			assertThat(item.durationMin()).isEqualTo(stored.stayMin());
			assertThat(item.placeRefId()).isEqualTo(stored.spot().placeRefId());
			assertThat(item.completed()).isTrue();
		}
		assertRestRelation(plan, 20);
		assertThat(plan.firstChangedIndex()).isGreaterThanOrEqualTo(2);
	}

	@Test
	@DisplayName("AC-ED-C5 마지막 완료 항목의 이동은 새 다음 항목에 맞게 바뀌지만 arrival·departure 는 불변이다")
	void boundaryItemKeepsTimesButUpdatesTravel() {
		EditScenario scenario = EditFixtures.scenario().completed(1, 2, 3).build();

		EditPlan plan = plan(scenario, remove(scenario.itemId(4)));

		WorkingItem boundary = plan.items().get(2);
		assertThat(boundary.arrivalTime()).isEqualTo(scenario.row(3).arrival());
		assertThat(boundary.departureTime()).isEqualTo(scenario.row(3).departure());
		assertThat(boundary.travelTimeToNextMin()).isEqualTo(EditFixtures.leg(spot(3), spot(5)).durationMin())
				.isNotEqualTo(scenario.row(3).travelToNextMin());
		assertThat(boundary.travelEstimated()).isEqualTo(EditFixtures.leg(spot(3), spot(5)).estimated());
		assertThat(boundary.completed()).isTrue();
	}

	@Test
	@DisplayName("AC-ED-C6 모든 항목 완료 후 맨 뒤 ADD: 앵커는 마지막 완료 항목, 귀가 구간을 새 마지막 항목 기준으로 다시 계산한다")
	void appendAfterEverythingCompleted() {
		EditScenario scenario = EditFixtures.scenario().restMin(10).completed(1, 2, 3, 4, 5).build();

		EditPlan plan = plan(scenario, add(spot(6), 5));

		assertMatchesFresh(plan, EditFixtures.scenario().spots(1, 2, 3, 4, 5, 6).restMin(10)
				.completed(1, 2, 3, 4, 5).build());
		assertThat(plan.items().get(4).arrivalTime()).isEqualTo(scenario.row(5).arrival());
		assertThat(plan.items().get(5).completed()).isFalse();
		assertThat(plan.after().returnTravelMin()).isEqualTo(EditFixtures.returnLeg(spot(6)).durationMin());
	}

	@Test
	@DisplayName("AC-ED-C6 모든 항목 완료 후 REMOVE 는 완료 규칙 400 이고 이동시간을 묻지 않는다")
	void removingCompletedItemIsRejectedWithoutCallingPorts() {
		EditScenario scenario = EditFixtures.scenario().completed(1, 2, 3, 4, 5).build();

		assertThatThrownBy(() -> plan(scenario, remove(105L))).isInstanceOfSatisfying(BusinessException.class,
				error -> assertThat(error.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST));
		assertThat(travel.callCount()).isZero();
	}

	@Test
	@DisplayName("AC-ED-C8 완료 항목이 없고 첫 항목이 바뀌면 앵커는 출발지·저장된 출발 시각이고 origin_travel 이 갱신된다")
	void firstItemChangeUsesDepartureAsAnchor() {
		EditScenario scenario = EditFixtures.scenario().build();

		EditPlan plan = plan(scenario, replace(scenario.itemId(1), spot(6)));

		assertMatchesFresh(plan, EditFixtures.scenario().spots(6, 2, 3, 4, 5).build());
		assertThat(plan.after().departureTime()).isEqualTo(scenario.departure());
		assertThat(plan.after().originTravelMin()).isEqualTo(EditFixtures.originLeg(spot(6)).durationMin())
				.isNotEqualTo(scenario.originTravelMin());
		assertThat(plan.after().originTravelEstimated()).isEqualTo(EditFixtures.originLeg(spot(6)).estimated());
	}

	// ---- R1·R2 ----

	@Test
	@DisplayName("AC-ED-R1 restMin=30: REMOVE·REPLACE·REORDER·ADD 각각 적용 후 모든 인접 쌍의 휴식이 30 이고 첫 방문·귀가 앞에는 없다")
	void restRelationHoldsAfterEveryOperation() {
		EditScenario scenario = EditFixtures.scenario().restMin(30).build();
		SessionCondition oftenSession = sessionWith(RestLevel.OFTEN, LocalTime.of(18, 0));

		assertRestRelation(plan(scenario, oftenSession, remove(103L)), 30);
		assertRestRelation(plan(scenario, oftenSession, replace(102L, spot(6))), 30);
		assertRestRelation(plan(scenario, oftenSession, reorder(105L, 102L, 103L, 104L, 101L)), 30);
		assertRestRelation(plan(scenario, oftenSession, add(spot(6), 2)), 30);
		assertRestRelation(plan(scenario, oftenSession, add(spot(6), 0)), 30);
		assertRestRelation(plan(scenario, oftenSession, remove(101L)), 30);
	}

	@Test
	@DisplayName("AC-ED-R1 완료 구간이 있어도 경계 쌍의 휴식 관계가 유지된다")
	void restRelationHoldsAcrossFrozenBoundary() {
		EditScenario scenario = EditFixtures.scenario().restMin(30).completed(1, 2).build();

		assertRestRelation(plan(scenario, remove(104L)), 30);
		assertRestRelation(plan(scenario, add(spot(6), 2)), 30);
		assertRestRelation(plan(scenario, reorder(101L, 102L, 105L, 104L, 103L)), 30);
	}

	@Test
	@DisplayName("AC-ED-R2 항목이 2개 이상이면 저장된 첫 쌍의 간격을 쓴다(세션 restLevel 과 달라도 저장 값이 우선)")
	void restMinIsDerivedFromStoredFirstPair() {
		EditScenario scenario = EditFixtures.scenario().restMin(15).build();
		SessionCondition otherLevel = sessionWith(RestLevel.OFTEN, LocalTime.of(18, 0));

		EditPlan withSession = plan(scenario, otherLevel, remove(104L));
		EditPlan withoutSession = plan(scenario, remove(104L));

		assertRestRelation(withSession, 15);
		assertRestRelation(withoutSession, 15);
		assertThat(withSession).isEqualTo(withoutSession);
	}

	@Test
	@DisplayName("AC-ED-R2 항목이 1개면 세션 restLevel(BASIC 15·OFTEN 30)을, 세션이 없거나 값이 없으면 0 을 쓴다")
	void restMinForSingleItemComesFromSession() {
		EditScenario single = EditFixtures.scenario().spots(1).build();
		JourneyEditOperationDto append = add(spot(2), 1);

		EditPlan basic = plan(single, sessionWith(RestLevel.BASIC, LocalTime.of(18, 0)), append);
		EditPlan often = plan(single, sessionWith(RestLevel.OFTEN, LocalTime.of(18, 0)), append);
		EditPlan noLevel = plan(single, sessionWith(null, LocalTime.of(18, 0)), append);
		EditPlan noSession = plan(single, append);

		assertRestRelation(basic, 15);
		assertRestRelation(often, 30);
		assertRestRelation(noLevel, 0);
		assertRestRelation(noSession, 0);
	}

	// ---- R3 ----

	@Test
	@DisplayName("AC-ED-R3 첫 변경 위치 앞 항목의 시각·이동·체류는 포트가 다른 값을 돌려줘도 저장 값 그대로다")
	void unchangedPrefixIgnoresPortValues() {
		EditScenario scenario = EditFixtures.scenario().build();
		travel.withLeg(ORIGIN, spot(1).point(), 99, true)
				.withLeg(spot(1).point(), spot(2).point(), 88, true)
				.withLeg(spot(2).point(), spot(3).point(), 77, true);

		EditPlan plan = plan(scenario, remove(scenario.itemId(4)));

		for (int index = 0; index < 2; index++) {
			WorkingItem item = plan.items().get(index);
			Row stored = scenario.row(index + 1);
			assertThat(item.arrivalTime()).isEqualTo(stored.arrival());
			assertThat(item.departureTime()).isEqualTo(stored.departure());
			assertThat(item.travelTimeToNextMin()).isEqualTo(stored.travelToNextMin());
			assertThat(item.travelEstimated()).isEqualTo(stored.travelEstimated());
		}
		assertThat(plan.after().originTravelMin()).isEqualTo(scenario.originTravelMin());
	}

	@Test
	@DisplayName("이동시간 행렬은 1회만 만들고 origin=출발지, 후보=[앵커 항목]+변경 뒤 방문이다(앵커가 출발지면 방문만)")
	void buildsOneMatrixForAnchorAndVisits() {
		EditScenario scenario = EditFixtures.scenario().build();

		plan(scenario, remove(scenario.itemId(3)));
		plan(scenario, remove(scenario.itemId(1)));

		assertThat(travel.calls()).hasSize(2);
		ScriptableTravelTimeService.Call afterVisit = travel.calls().get(0);
		ScriptableTravelTimeService.Call fromOrigin = travel.calls().get(1);
		assertThat(afterVisit.origin()).isEqualTo(ORIGIN);
		assertThat(afterVisit.candidates()).extracting(PlaceCandidateDto::placeRefId)
				.containsExactly(spot(2).placeRefId(), spot(4).placeRefId(), spot(5).placeRefId());
		assertThat(fromOrigin.candidates()).extracting(PlaceCandidateDto::placeRefId)
				.containsExactly(spot(2).placeRefId(), spot(3).placeRefId(), spot(4).placeRefId(),
						spot(5).placeRefId());
		assertThat(afterVisit.transactionActive()).isFalse();
	}

	// ---- R4 ----

	@Test
	@DisplayName("AC-ED-R4 새 항목의 체류는 StayTimePolicy(stayMin → durationMin → 카테고리 기본값), 유지 항목은 저장된 durationMin")
	void stayMinutesFollowPolicyForNewAndStoredForKept() {
		PlaceCandidateDto withStay = new PlaceCandidateDto(PlaceType.LOCAL_POI, 920_001L, "체류지정", PlaceCategory.FOOD,
				spot(6).point(), DataSource.PLAN_B_TEAM, null, 25, null, 75, null, 0.1);
		PlaceCandidateDto withDuration = new PlaceCandidateDto(PlaceType.LOCAL_POI, 920_002L, "소요시간만",
				PlaceCategory.FOOD, spot(7).point(), DataSource.PLAN_B_TEAM, null, null, null, 75, null, 0.1);
		PlaceCandidateDto withNothing = new PlaceCandidateDto(PlaceType.LOCAL_POI, 920_003L, "기본값",
				PlaceCategory.EXPERIENCE, spot(8).point(), DataSource.PLAN_B_TEAM, null, null, null, null, null, 0.1);
		resolver.put(withStay).put(withDuration).put(withNothing);
		EditScenario scenario = EditFixtures.scenario().spots(1, 2).build();

		EditPlan plan = plan(scenario, addPlace(withStay, 2), addPlace(withDuration, 3), addPlace(withNothing, 4));

		assertThat(plan.items()).extracting(WorkingItem::durationMin)
				.containsExactly(scenario.row(1).stayMin(), scenario.row(2).stayMin(), 25, 75, 90);
	}

	@Test
	@DisplayName("AC-ED-R4 저장된 durationMin 이 정책 값과 달라도 유지 항목은 저장된 값을 쓰고, null 이면 정책(카테고리 기본값)을 쓴다")
	void keptItemsUseStoredDurationOrPolicyWhenNull() {
		EditScenario scenario = EditFixtures.scenario().build();
		Journey journey = scenario.toEntity();
		JourneyItem third = journey.getItems().get(2);
		third.schedule(third.getArrivalTime(), third.getArrivalTime().plusMinutes(55), 55,
				third.getTravelTimeToNextMin(), third.isTravelEstimated());
		JourneyItem fourth = journey.getItems().get(3);
		fourth.schedule(fourth.getArrivalTime(), fourth.getArrivalTime().plusMinutes(40), null,
				fourth.getTravelTimeToNextMin(), fourth.isTravelEstimated());
		JourneyEditBase base = new JourneyEditBase(JourneyResponseDto.from(journey), scenario.sessionId());

		EditPlan plan = planner.plan(base, null, List.of(remove(102L)));

		WorkingItem keptThird = plan.items().get(1);
		WorkingItem keptFourth = plan.items().get(2);
		assertThat(keptThird.durationMin()).isEqualTo(55);
		assertThat(Duration.between(keptThird.arrivalTime(), keptThird.departureTime()).toMinutes()).isEqualTo(55);
		int policyDefault = stayTimePolicy.stayMinOf(new PlaceCandidateDto(keptFourth.placeType(),
				keptFourth.placeRefId(), keptFourth.placeName(), keptFourth.category(), keptFourth.point(),
				keptFourth.source(), null, null, null, null, null, 0.0));
		assertThat(Duration.between(keptFourth.arrivalTime(), keptFourth.departureTime()).toMinutes())
				.isEqualTo(policyDefault);
	}

	// ---- R5·R6 ----

	@Test
	@DisplayName("AC-ED-R5 deltaReturnMin = after.returnArrivalTime - before.returnArrivalTime(분): ADD 는 양수, REMOVE 는 음수")
	void deltaReturnMinIsMinutesBetweenReturnArrivals() {
		EditScenario scenario = EditFixtures.scenario().build();

		EditPlan appended = plan(scenario, add(spot(6), 5));
		EditPlan removed = plan(scenario, remove(103L));

		EditScenario appendedFresh = EditFixtures.scenario().spots(1, 2, 3, 4, 5, 6).build();
		EditScenario removedFresh = EditFixtures.scenario().spots(1, 2, 4, 5).build();
		long expectedAppended = Duration.between(scenario.returnArrival(), appendedFresh.returnArrival()).toMinutes();
		long expectedRemoved = Duration.between(scenario.returnArrival(), removedFresh.returnArrival()).toMinutes();
		assertThat(appended.deltaReturnMin()).isEqualTo((int) expectedAppended).isPositive();
		assertThat(removed.deltaReturnMin()).isEqualTo((int) expectedRemoved).isNegative();
		assertSameInstant(appended.before().returnArrivalTime(), scenario.returnArrival(), "before.returnArrivalTime");
		assertThat(appended.before()).isEqualTo(scenario.response().timing());
	}

	@Test
	@DisplayName("AC-ED-R6 귀가 도착 == 가용 종료 → false, 1분 늦음 → true, 1분 이름 → false (출발일 + 세션 availableTimeEnd)")
	void overAvailableTimeBoundary() {
		EditScenario scenario = EditFixtures.scenario().build();
		OffsetDateTime returnArrival = EditFixtures.scenario().spots(1, 2, 3, 4, 5, 6).build().returnArrival();
		LocalTime exact = returnArrival.toLocalTime();
		JourneyEditOperationDto append = add(spot(6), 5);

		EditPlan equal = plan(scenario, sessionWith(null, exact), append);
		EditPlan oneMinuteLate = plan(scenario, sessionWith(null, exact.minusMinutes(1)), append);
		EditPlan oneMinuteEarly = plan(scenario, sessionWith(null, exact.plusMinutes(1)), append);

		assertThat(equal.overAvailableTime()).isFalse();
		assertThat(oneMinuteLate.overAvailableTime()).isTrue();
		assertThat(oneMinuteEarly.overAvailableTime()).isFalse();
		assertSameInstant(equal.availableEnd(), returnArrival, "availableEnd");
	}

	@Test
	@DisplayName("AC-ED-R6 세션이 없거나 availableTimeEnd 가 없으면 가용 종료는 출발일 18:00 이다")
	void defaultAvailableEndIsSixPm() {
		EditScenario scenario = EditFixtures.scenario().build();
		OffsetDateTime sixPm = OffsetDateTime.of(EditFixtures.DATE, LocalTime.of(18, 0), EditFixtures.KST);

		EditPlan noSession = plan(scenario, add(spot(6), 5));
		EditPlan noEnd = plan(scenario, OrchestrationFixtures.session().times(LocalTime.of(8, 0), null).build(),
				add(spot(6), 5));

		assertSameInstant(noSession.availableEnd(), sixPm, "세션 없음");
		assertSameInstant(noEnd.availableEnd(), sixPm, "종료 시각 없음");
	}

	@Test
	@DisplayName("AC-ED-R6 가용 종료가 18:00 이고 귀가가 18:00 이후면 true 이다(세션 없음)")
	void overSixPmWithoutSession() {
		EditScenario late = EditFixtures.scenario().departure(
				OffsetDateTime.of(EditFixtures.DATE, LocalTime.of(14, 0), EditFixtures.KST)).build();

		EditPlan plan = plan(late, add(spot(6), 5));

		assertThat(plan.after().returnArrivalTime()).isAfter(OffsetDateTime.of(EditFixtures.DATE,
				LocalTime.of(18, 0), EditFixtures.KST));
		assertThat(plan.overAvailableTime()).isTrue();
	}

	// ---- R10 ----

	@Test
	@DisplayName("AC-ED-R10 EditPlanner 는 JourneyEngine.plan·RatingWeightProvider 를 쓰지 않는다(필드에 FixedOrderScheduler 뿐)")
	void plannerDoesNotDependOnEnginePlan() {
		for (Field field : EditPlanner.class.getDeclaredFields()) {
			assertThat(field.getType()).isNotEqualTo(JourneyEngine.class).isNotEqualTo(RatingWeightProvider.class);
		}
		assertThat(Arrays.stream(EditPlanner.class.getDeclaredFields()).map(Field::getType).toList())
				.contains(JourneyEngine.FixedOrderScheduler.class);
	}

	// ---- R11 ----

	@Test
	@DisplayName("AC-ED-R11 출발·귀가 정보(timing·origin)가 없으면 400 '출발·귀가 정보가 없는 일정은 수정할 수 없습니다.'")
	void journeyWithoutTimingCannotBeEdited() {
		JourneyEditBase base = withoutTiming(EditFixtures.scenario().build().base());

		assertThatThrownBy(() -> planner.plan(base, null, List.of(remove(103L))))
				.isInstanceOfSatisfying(BusinessException.class, error -> {
					assertThat(error.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST);
					assertThat(error.getMessage()).isEqualTo("출발·귀가 정보가 없는 일정은 수정할 수 없습니다.");
				});
	}

	// ---- R12 ----

	@Test
	@DisplayName("AC-ED-R12 TravelTimeService 가 ROUTE_CALL_FAILED 를 던지면 그대로 전파된다(502)")
	void routeCallFailureIsPropagated() {
		BusinessException failure = new BusinessException(ErrorCode.ROUTE_CALL_FAILED);
		travel.failWith(failure);
		EditScenario scenario = EditFixtures.scenario().build();

		assertThatThrownBy(() -> plan(scenario, remove(103L))).isSameAs(failure);
	}

	@Test
	@DisplayName("AC-ED-R12 행렬에 필요한 구간이 없으면 IllegalStateException 이고 메시지에 좌표가 없다(500)")
	void missingLegSurfacesAsIllegalState() {
		travel.omitLeg(spot(2).point(), spot(4).point());
		EditScenario scenario = EditFixtures.scenario().build();

		assertThatThrownBy(() -> plan(scenario, remove(103L))).isInstanceOf(IllegalStateException.class)
				.satisfies(error -> assertThat(error.getMessage()).doesNotContain("35.").doesNotContain("127."));
	}

	// ---- 포트 호출 수 ----

	@Test
	@DisplayName("PlaceResolver 는 ADD·REPLACE 마다 1번씩만 부르고 REMOVE·REORDER 에서는 부르지 않는다")
	void placeResolverIsCalledOnlyForAddAndReplace() {
		EditScenario scenario = EditFixtures.scenario().build();

		plan(scenario, remove(101L), reorder(105L, 104L, 103L, 102L));
		assertThat(resolver.callCount()).isZero();

		plan(scenario, add(spot(6), 5), replace(101L, spot(7)));
		assertThat(resolver.calls()).extracting(ScriptablePlaceResolver.Call::placeRefId)
				.containsExactly(spot(6).placeRefId(), spot(7).placeRefId());
		assertThat(resolver.calls()).allMatch(call -> !call.transactionActive());
	}

	// ---- P4·T3 ----

	@Test
	@DisplayName("AC-ED-P4 같은 입력으로 두 번 계산하면 결과가 equals 이다(새로 만든 같은 값 포함)")
	void planningIsDeterministic() {
		EditScenario scenario = EditFixtures.scenario().restMin(15).completed(1).build();
		JourneyEditOperationDto[] operations = {remove(103L), add(spot(6), 3), replace(105L, spot(7))};

		EditPlan first = plan(scenario, operations);
		EditPlan second = plan(scenario, operations);
		EditPlan third = planner.plan(EditFixtures.scenario().restMin(15).completed(1).build().base(), null,
				Arrays.asList(operations));

		assertThat(second).isEqualTo(first);
		assertThat(third).isEqualTo(first);
	}

	@Test
	@DisplayName("AC-ED-T3 새 시각은 앵커 + 이동 + 휴식 + 체류의 분 단위 합이고 초 이하는 0 이다")
	void timesAreWholeMinuteArithmetic() {
		EditScenario scenario = EditFixtures.scenario().restMin(25).build();

		EditPlan plan = plan(scenario, remove(102L), add(spot(6), 1));

		WorkingItem anchor = plan.items().get(0);
		WorkingItem added = plan.items().get(1);
		long expectedArrival = Duration.between(scenario.row(1).departure(), added.arrivalTime()).toMinutes();
		assertThat(expectedArrival).isEqualTo(EditFixtures.leg(spot(1), spot(6)).durationMin() + 25L);
		assertThat(Duration.between(added.arrivalTime(), added.departureTime()).toMinutes())
				.isEqualTo(spot(6).stayMin());
		assertThat(anchor.departureTime()).isEqualTo(scenario.row(1).departure());
		for (WorkingItem item : plan.items()) {
			assertThat(item.arrivalTime().getSecond()).isZero();
			assertThat(item.arrivalTime().getNano()).isZero();
			assertThat(item.departureTime().getSecond()).isZero();
		}
		assertThat(plan.after().returnArrivalTime().getSecond()).isZero();
	}

	@Test
	@DisplayName("지문: EditPlan.baseFingerprint 는 읽기 단계의 JourneyEditBase.fingerprint() 와 같다")
	void planCarriesBaseFingerprint() {
		EditScenario scenario = EditFixtures.scenario().build();
		JourneyEditBase base = scenario.base();

		EditPlan plan = planner.plan(base, null, List.of(remove(103L)));

		assertThat(plan.baseFingerprint()).isEqualTo(base.fingerprint()).isNotBlank();
	}

	@Test
	@DisplayName("계산은 입력 JourneyEditBase 를 바꾸지 않는다(불변 입력)")
	void inputBaseIsNotMutated() {
		EditScenario scenario = EditFixtures.scenario().build();
		JourneyEditBase base = scenario.base();
		JourneyResponseDto before = base.journey();

		planner.plan(base, null, List.of(remove(103L), add(spot(6), 1)));

		assertThat(base.journey()).isEqualTo(before).isEqualTo(scenario.response());
	}
}
