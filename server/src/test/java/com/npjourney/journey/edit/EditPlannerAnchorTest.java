package com.npjourney.journey.edit;

import static com.npjourney.journey.integration.EditFixtures.spot;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.EditOperationType;
import com.npjourney.journey.dto.JourneyEditBase;
import com.npjourney.journey.dto.JourneyEditOperationDto;
import com.npjourney.journey.dto.JourneyItemAddRequestDto;
import com.npjourney.journey.dto.JourneyItemReplaceRequestDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.integration.EditFixtures;
import com.npjourney.journey.integration.EditFixtures.EditScenario;
import com.npjourney.journey.integration.EditFixtures.Row;
import com.npjourney.journey.integration.EditFixtures.ScenarioBuilder;
import com.npjourney.journey.integration.EditFixtures.Spot;
import com.npjourney.journey.integration.ScriptablePlaceResolver;
import com.npjourney.journey.integration.ScriptableTravelTimeService;
import com.npjourney.pipeline.engine.StayTimePolicy;
import com.npjourney.pipeline.engine.StayTimeProperties;
import java.io.IOException;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 재계획 직후 편집의 앵커 시각 한계(AC-MG-A1~A5, A7, A8; replan.handoff 7.4 #3). 재계획 확정 후 일정은 마지막 동결 항목 f 와
 * 새 첫 항목 r1 사이에 휴식이 아닌 "현재 시각까지의 대기 W"를 가진다. 이후 r1 을 교체·삭제하거나 그 자리에 항목을 더하면 앵커가
 * f 의 출발 시각이라 W 가 사라져 새 도착이 현재 시각보다 이르게 잡힌다. 저장 시각을 손으로 넣은 일정(휴식 15)으로 재현한다.
 *
 * <p>4개 일정(동결 2): f0 08:00~08:30(이동 15) → f 09:00~10:00(이동 20) → [경계 쌍 W=35, 간격 50] → r1 11:10~12:10(이동 25) →
 * r2 12:50~13:20. 첫 쌍(f0,f)이 일관된 휴식 15 라 수정 전에도 restMin=15 이고, 그래서 새 첫 도착이 10:35(=10:00+15+20)로
 * 잡혀 재현된다. 3개 일정(동결 1, Handoff 5.5 수치 예 그대로)에서는 첫 쌍이 경계 쌍이라 restMin 이 50 으로 부풀어 새 첫 도착은
 * 우연히 11:10 이지만 이후 쌍의 휴식이 50 이 된다(A2).
 */
@DisplayName("EditPlanner 앵커 시각·restMin 경계 쌍 (AC-MG-A1~A8, Spring 없음: 포트 스텁)")
class EditPlannerAnchorTest {

	private static final int REST = 15;

	private final ScriptablePlaceResolver resolver = ScriptablePlaceResolver.withSpots();
	private final ScriptableTravelTimeService travel = ScriptableTravelTimeService.scenario();
	private final EditPlanner planner = new EditPlanner(resolver, travel,
			new StayTimePolicy(StayTimeProperties.defaults()));

	@BeforeEach
	void scriptTheLegFromFrozenItemToTheNewPlace() {
		travel.withLeg(spot(1).point(), spot(6).point(), 20, false);
	}

	// ---- 도우미 ----

	private static OffsetDateTime at(String hhmm) {
		return OffsetDateTime.of(EditFixtures.DATE, LocalTime.parse(hhmm), EditFixtures.KST);
	}

	/** 저장 시각을 손으로 넣는 한 줄(장소는 시나리오의 같은 순번 장소). */
	private record Stored(String arrival, String departure, int stayMin, Integer travelToNextMin) {
	}

	private static JourneyEditBase baseOf(ScenarioBuilder builder, Stored... stored) {
		EditScenario scenario = builder.build();
		Journey journey = scenario.toEntity();
		for (int index = 0; index < stored.length; index++) {
			Stored row = stored[index];
			journey.getItems().get(index).schedule(at(row.arrival()), at(row.departure()), row.stayMin(),
					row.travelToNextMin(), false);
		}
		return new JourneyEditBase(JourneyResponseDto.from(journey), scenario.sessionId());
	}

	/** f0(spot4) · f(spot1) · r1(spot2) · r2(spot3), 앞의 2개 완료. 경계 쌍 (f, r1) 의 간격은 휴식 15 + extraWaitBeyondRest 이다(35 → 간격 50). */
	private static JourneyEditBase fourItemJourney(int extraWaitBeyondRest) {
		OffsetDateTime r1Arrival = at("10:00").plusMinutes(20L + REST + extraWaitBeyondRest);
		OffsetDateTime r1Departure = r1Arrival.plusMinutes(60);
		OffsetDateTime r2Arrival = r1Departure.plusMinutes(25L + REST);
		return baseOf(EditFixtures.scenario().spots(4, 1, 2, 3).restMin(REST).completed(1, 2)
				.departure(at("07:30")),
				new Stored("08:00", "08:30", 30, 15),
				new Stored("09:00", "10:00", 60, 20),
				new Stored(r1Arrival.toLocalTime().toString(), r1Departure.toLocalTime().toString(), 60, 25),
				new Stored(r2Arrival.toLocalTime().toString(), r2Arrival.plusMinutes(30).toLocalTime().toString(), 30,
						null));
	}

	/** Handoff 5.5 의 수치 예 그대로의 3개 일정(동결 1): f 09:00~10:00(이동 20) · r1 11:10~12:10(이동 25) · r2 12:50~13:20. */
	private static JourneyEditBase threeItemJourney() {
		return baseOf(EditFixtures.scenario().spots(1, 2, 3).restMin(REST).completed(1).departure(at("08:45")),
				new Stored("09:00", "10:00", 60, 20),
				new Stored("11:10", "12:10", 60, 25),
				new Stored("12:50", "13:20", 30, null));
	}

	private static JourneyEditBase twoItemJourney() {
		return baseOf(EditFixtures.scenario().spots(1, 2).restMin(REST).completed(1).departure(at("08:45")),
				new Stored("09:00", "10:00", 60, 20),
				new Stored("11:10", "12:10", 60, null));
	}

	private static JourneyEditOperationDto replace(long itemId, Spot with) {
		return new JourneyEditOperationDto(EditOperationType.REPLACE, itemId, null,
				new JourneyItemReplaceRequestDto(with.placeType(), with.placeRefId()), null);
	}

	private static JourneyEditOperationDto remove(long itemId) {
		return new JourneyEditOperationDto(EditOperationType.REMOVE, itemId, null, null, null);
	}

	private static JourneyEditOperationDto add(Spot spot, int afterSeqNo) {
		return new JourneyEditOperationDto(EditOperationType.ADD, null,
				new JourneyItemAddRequestDto(spot.placeType(), spot.placeRefId(), afterSeqNo), null, null);
	}

	private EditPlan plan(JourneyEditBase base, JourneyEditOperationDto... operations) {
		return planner.plan(base, null, List.of(operations));
	}

	/** items[index] 의 출발 → items[index+1] 의 도착 사이 분에서 items[index] 의 이동 분을 뺀 값. */
	private static long gapAfter(EditPlan plan, int index) {
		WorkingItem current = plan.items().get(index);
		WorkingItem next = plan.items().get(index + 1);
		return Duration.between(current.departureTime(), next.arrivalTime()).toMinutes() - current.travelTimeToNextMin();
	}

	private static void assertSameInstant(OffsetDateTime actual, OffsetDateTime expected, String what) {
		assertThat(actual).as(what).isNotNull();
		assertThat(actual.toInstant()).as(what).isEqualTo(expected.toInstant());
	}

	// ---- A1: 재현 → 수정 ----

	@Test
	@DisplayName("AC-MG-A1 f→X 이동 20분인 X 로 r1 을 REPLACE 하면 새 첫 도착은 11:10(앵커 10:35 + 휴식 15 + 이동 20 = 저장된 r1 도착)이다 — 수정 전에는 10:35 로 현재 시각(11:00)보다 이르다")
	void replacingTheFirstReassignedItemKeepsTheStoredArrival() {
		JourneyEditBase base = fourItemJourney(35);

		EditPlan plan = plan(base, replace(103L, spot(6)));

		WorkingItem placed = plan.items().get(2);
		assertThat(placed.placeRefId()).isEqualTo(spot(6).placeRefId());
		assertSameInstant(placed.arrivalTime(), at("11:10"), "새 첫 항목 도착");
		assertThat(placed.arrivalTime()).as("현재 시각(11:00)보다 이르지 않다").isAfterOrEqualTo(at("11:00"));
		assertSameInstant(plan.items().get(1).departureTime(), at("10:00"), "동결 항목 f 의 출발은 저장 그대로");
		assertThat(plan.firstChangedIndex()).isEqualTo(2);
	}

	@Test
	@DisplayName("AC-MG-A1 r1 을 REMOVE 하면 첫 재배정 방문(r2)의 도착은 stored[r1].도착 − 20 + 새 이동(f→r2 14분) = 11:04 이다 — 수정 전에는 10:29")
	void removingTheFirstReassignedItemKeepsTheStoredArrivalMinusOldTravelPlusNewTravel() {
		JourneyEditBase base = fourItemJourney(35);

		EditPlan plan = plan(base, remove(103L));

		WorkingItem firstReassigned = plan.items().get(2);
		assertThat(firstReassigned.placeRefId()).isEqualTo(spot(3).placeRefId());
		long newLegMin = EditFixtures.leg(spot(1), spot(3)).durationMin();
		assertSameInstant(firstReassigned.arrivalTime(), at("11:10").minusMinutes(20).plusMinutes(newLegMin),
				"첫 재배정 방문 도착");
		assertSameInstant(firstReassigned.arrivalTime(), at("11:04"), "첫 재배정 방문 도착(11:04)");
	}

	@Test
	@DisplayName("AC-MG-A1 앵커 f 바로 뒤(afterSeqNo=2)에 X 를 ADD 하면 X 의 도착은 11:10 이고 r1 은 X 의 출발 + 이동 + 휴식으로 이어진다 — 수정 전 X 는 10:35")
	void addingRightAfterTheAnchorKeepsTheStoredArrival() {
		JourneyEditBase base = fourItemJourney(35);

		EditPlan plan = plan(base, add(spot(6), 2));

		WorkingItem added = plan.items().get(2);
		assertThat(added.placeRefId()).isEqualTo(spot(6).placeRefId());
		assertSameInstant(added.arrivalTime(), at("11:10"), "추가한 항목 도착");
		WorkingItem pushedR1 = plan.items().get(3);
		assertThat(pushedR1.placeRefId()).isEqualTo(spot(2).placeRefId());
		assertThat(Duration.between(added.departureTime(), pushedR1.arrivalTime()).toMinutes())
				.isEqualTo(added.travelTimeToNextMin() + (long) REST);
	}

	// ---- A2: restMin 경계 쌍 제외 ----

	@Test
	@DisplayName("AC-MG-A2 4개 일정에서 r1 을 REPLACE 하면 재배정된 인접 쌍의 휴식은 15 이고(경계 쌍은 대기 50 을 유지), 수정 전에는 첫 쌍이 일관돼 15 라 경계 쌍이 15 로 줄어든다")
	void restBetweenReassignedItemsIsFifteenAndTheBoundaryWaitIsKept() {
		JourneyEditBase base = fourItemJourney(35);

		EditPlan plan = plan(base, replace(103L, spot(6)));

		assertThat(gapAfter(plan, 0)).as("동결 구간 안의 쌍 (f0,f)").isEqualTo(REST);
		assertThat(gapAfter(plan, 1)).as("경계 쌍 (f,X): 현재 시각까지의 대기 35 + 휴식 15 가 유지된다").isEqualTo(50);
		assertThat(gapAfter(plan, 2)).as("재배정 쌍 (X,r2)").isEqualTo(REST);
	}

	@Test
	@DisplayName("AC-MG-A2 3개 일정(Handoff 수치 예, 동결 1)에서 r2 뒤에 장소를 ADD 하면 새 인접 쌍의 휴식은 15 이다 — 수정 전에는 첫 쌍이 경계 쌍이라 50 으로 부풀었다")
	void addingAfterTheLastItemUsesRestFifteenNotTheBoundaryGap() {
		JourneyEditBase base = threeItemJourney();

		EditPlan plan = plan(base, add(spot(6), 3));

		assertThat(gapAfter(plan, 2)).as("(r2, 새 항목) 휴식").isEqualTo(REST);
		assertSameInstant(plan.items().get(3).arrivalTime(),
				at("13:20").plusMinutes(REST + EditFixtures.leg(spot(3), spot(6)).durationMin()), "새 항목 도착");
	}

	@Test
	@DisplayName("AC-MG-A2 3개 일정에서 r1 을 REPLACE 하면 새 첫 도착은 11:10, 그 뒤 쌍(X,r2)의 휴식은 15 이다 — 수정 전에는 첫 도착은 같지만 뒤 쌍이 50")
	void replacingInTheThreeItemJourneyKeepsLaterRestAtFifteen() {
		JourneyEditBase base = threeItemJourney();

		EditPlan plan = plan(base, replace(102L, spot(6)));

		assertSameInstant(plan.items().get(1).arrivalTime(), at("11:10"), "새 첫 항목 도착");
		assertThat(gapAfter(plan, 1)).as("(X, r2) 휴식").isEqualTo(REST);
	}

	// ---- A3: 대기 없는 일관된 일정 회귀 ----

	@Test
	@DisplayName("AC-MG-A3 모든 간격이 휴식 15 인 일정(EditFixtures)에서는 앵커가 저장 출발 시각 그대로라 새 도착 = 앵커 출발 + 휴식 + 이동이다")
	void consistentScheduleKeepsTheStoredDepartureAsAnchor() {
		EditScenario scenario = EditFixtures.scenario().restMin(REST).completed(1, 2).build();

		EditPlan replaced = planner.plan(scenario.base(), null, List.of(replace(scenario.itemId(3), spot(6))));
		EditPlan removed = planner.plan(scenario.base(), null, List.of(remove(scenario.itemId(3))));

		Row anchor = scenario.row(2);
		assertSameInstant(replaced.items().get(2).arrivalTime(),
				anchor.departure().plusMinutes(REST + EditFixtures.leg(spot(2), spot(6)).durationMin()), "REPLACE 도착");
		assertSameInstant(removed.items().get(2).arrivalTime(),
				anchor.departure().plusMinutes(REST + EditFixtures.leg(spot(2), spot(4)).durationMin()), "REMOVE 도착");
	}

	// ---- A4: 대기가 휴식보다 짧음 ----

	@Test
	@DisplayName("AC-MG-A4 경계 쌍 대기가 휴식보다 짧으면(W=5, 휴식 15) 초과 간격이 0 이라 앵커는 불변이다: REPLACE 새 도착 = 10:00 + 15 + 20 = 10:35")
	void waitShorterThanRestLeavesTheAnchorUntouched() {
		JourneyEditBase base = fourItemJourney(5 - REST);

		EditPlan plan = plan(base, replace(103L, spot(6)));

		assertSameInstant(plan.items().get(2).arrivalTime(), at("10:35"), "새 첫 항목 도착");
		assertThat(gapAfter(plan, 2)).as("(X, r2) 휴식").isEqualTo(REST);
	}

	// ---- A5: 경계 쌍만 남은 일정 ----

	@Test
	@DisplayName("AC-MG-A5 항목 2개 + 동결 1개에서는 경계 쌍을 건너뛸 수 없어 기존 규칙(첫 쌍 간격 50)으로 restMin 을 정한다: r1 뒤 ADD 는 12:10 + 50 + 이동")
	void onlyTheBoundaryPairLeftFallsBackToTheFirstPairRule() {
		JourneyEditBase base = twoItemJourney();

		EditPlan added = plan(base, add(spot(6), 2));
		EditPlan replaced = plan(base, replace(102L, spot(6)));

		assertSameInstant(added.items().get(2).arrivalTime(),
				at("12:10").plusMinutes(50 + EditFixtures.leg(spot(2), spot(6)).durationMin()), "ADD 도착(기존 규칙 restMin=50)");
		assertSameInstant(replaced.items().get(1).arrivalTime(), at("11:10"), "REPLACE 도착");
	}

	// ---- A7: 한계 고정 ----

	@Test
	@DisplayName("AC-MG-A7 미완료 해제 후 옛 경계 쌍 (c,d) 가 재배정 범위 안에 들어오면 대기 35 는 사라지고 휴식 15 로 정규화된다(현재 동작 고정, 한계 7.4 #1(a))")
	void waitInsideTheReassignedRangeIsNormalizedToRest() {
		EditScenario scenario = EditFixtures.scenario().restMin(REST).completed(1, 2).build();
		Journey journey = scenario.toEntity();
		int wait = 35;
		for (int seqNo = 4; seqNo <= 5; seqNo++) {
			Row row = scenario.row(seqNo);
			journey.getItems().get(seqNo - 1).schedule(row.arrival().plusMinutes(wait), row.departure().plusMinutes(wait),
					row.stayMin(), row.travelToNextMin(), row.travelEstimated());
		}
		JourneyEditBase base = new JourneyEditBase(JourneyResponseDto.from(journey), scenario.sessionId());

		EditPlan plan = planner.plan(base, null, List.of(remove(scenario.itemId(3))));

		WorkingItem normalized = plan.items().get(2);
		assertThat(normalized.placeRefId()).isEqualTo(spot(4).placeRefId());
		assertSameInstant(normalized.arrivalTime(),
				scenario.row(2).departure().plusMinutes(REST + EditFixtures.leg(spot(2), spot(4)).durationMin()),
				"d 의 도착: 옛 대기 35 분이 반영되지 않는다");
		assertThat(gapAfter(plan, 2)).as("(d, e) 휴식").isEqualTo(REST);
	}

	// ---- A8: 구조 ----

	@Test
	@DisplayName("AC-MG-A8 EditPlanner 는 서버 시계를 쓰지 않는다(Clock·now( 없음)")
	void plannerDoesNotUseTheServerClock() throws IOException {
		String source = Files.readString(Path.of("src/main/java/com/npjourney/journey/edit/EditPlanner.java"));

		assertThat(source).doesNotContain("Clock").doesNotContain("now(");
	}
}
