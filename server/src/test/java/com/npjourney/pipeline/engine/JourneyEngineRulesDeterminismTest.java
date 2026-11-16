package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.END_LATE;
import static com.npjourney.pipeline.engine.EngineFixtures.F1_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.F2_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.F3_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.ME2_INSERTED;
import static com.npjourney.pipeline.engine.EngineFixtures.ST1_REDUCED;
import static com.npjourney.pipeline.engine.EngineFixtures.at;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Candidates;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Matrix;
import static com.npjourney.pipeline.engine.EngineFixtures.deadlineReplacementCandidates;
import static com.npjourney.pipeline.engine.EngineFixtures.deadlineReplacementMatrix;
import static com.npjourney.pipeline.engine.EngineFixtures.dinnerCandidates;
import static com.npjourney.pipeline.engine.EngineFixtures.e1;
import static com.npjourney.pipeline.engine.EngineFixtures.engine;
import static com.npjourney.pipeline.engine.EngineFixtures.f1;
import static com.npjourney.pipeline.engine.EngineFixtures.f2;
import static com.npjourney.pipeline.engine.EngineFixtures.food;
import static com.npjourney.pipeline.engine.EngineFixtures.inputWith;
import static com.npjourney.pipeline.engine.EngineFixtures.mealCandidates;
import static com.npjourney.pipeline.engine.EngineFixtures.refIds;
import static com.npjourney.pipeline.engine.EngineFixtures.route;
import static com.npjourney.pipeline.engine.EngineFixtures.s1;
import static com.npjourney.pipeline.engine.EngineFixtures.schedule;
import static com.npjourney.pipeline.engine.EngineFixtures.staminaCandidates;
import static com.npjourney.pipeline.engine.EngineFixtures.t60;
import static com.npjourney.pipeline.engine.EngineFixtures.travelEstimates;
import static com.npjourney.pipeline.engine.EngineFixtures.uniformMatrix;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

@DisplayName("JourneyEngine 새 규칙의 결정론·오프셋·estimated (AC-DT1~DT5)")
class JourneyEngineRulesDeterminismTest {

	/** 호출마다 새 인스턴스로 같은 값의 입력·행렬을 만든다. */
	record Scenario(PlanInputDto input, TravelTimeMatrix matrix, int expectedSlots) {
	}

	private static Scenario st1Given() {
		List<PlaceCandidateDto> candidates = staminaCandidates();
		return new Scenario(inputWith(candidates, END_LATE, StaminaLevel.LIGHT, null),
				uniformMatrix(candidates), 6);
	}

	private static Scenario me2Given() {
		List<PlaceCandidateDto> candidates = mealCandidates();
		return new Scenario(inputWith(candidates, END_LATE, null, null), uniformMatrix(candidates), 5);
	}

	private static Scenario me7Given() {
		List<PlaceCandidateDto> candidates = dinnerCandidates();
		return new Scenario(inputWith(candidates, at("13:00"), at("23:00"), StaminaLevel.ACTIVE, null),
				uniformMatrix(candidates), 7);
	}

	private static Scenario re5Given() {
		return new Scenario(inputWith(b0Candidates(), at("13:20"), null, 15), b0Matrix(), 2);
	}

	private static Scenario pr3Given() {
		List<PlaceCandidateDto> candidates = staminaCandidates();
		return new Scenario(inputWith(candidates, at("14:19"), StaminaLevel.LIGHT, null),
				uniformMatrix(candidates), 3);
	}

	private static Scenario pr4LightGiven() {
		List<PlaceCandidateDto> candidates = deadlineReplacementCandidates();
		return new Scenario(inputWith(candidates, at("13:35"), StaminaLevel.LIGHT, null),
				deadlineReplacementMatrix(candidates), 2);
	}

	static Stream<Arguments> scenarios() {
		return Stream.of(
				Arguments.of("AC-ST1", (Supplier<Scenario>) JourneyEngineRulesDeterminismTest::st1Given),
				Arguments.of("AC-ME2", (Supplier<Scenario>) JourneyEngineRulesDeterminismTest::me2Given),
				Arguments.of("AC-ME7(i)", (Supplier<Scenario>) JourneyEngineRulesDeterminismTest::me7Given),
				Arguments.of("AC-RE5(i)", (Supplier<Scenario>) JourneyEngineRulesDeterminismTest::re5Given),
				Arguments.of("AC-PR3", (Supplier<Scenario>) JourneyEngineRulesDeterminismTest::pr3Given),
				Arguments.of("AC-PR4(ii)", (Supplier<Scenario>) JourneyEngineRulesDeterminismTest::pr4LightGiven));
	}

	// ---- AC-DT1 ----

	@ParameterizedTest(name = "AC-DT1: {0} Given — 같은 입력·행렬로 두 번 plan 하면 equals (슬롯 수도 확인)")
	@MethodSource("scenarios")
	void acDt1_samePlanTwiceIsEqual(String name, Supplier<Scenario> given) {
		Scenario scenario = given.get();
		JourneyEngine engine = engine();

		TimelineDto first = engine.plan(scenario.input(), scenario.matrix());
		TimelineDto second = engine.plan(scenario.input(), scenario.matrix());

		assertThat(first.slots()).hasSize(scenario.expectedSlots());
		assertThat(second).isEqualTo(first);
	}

	@ParameterizedTest(name = "AC-DT1: {0} Given — 새 입력·행렬·새 엔진(새 defaults())으로도 equals")
	@MethodSource("scenarios")
	void acDt1_freshInstancesGiveEqualPlan(String name, Supplier<Scenario> given) {
		Scenario first = given.get();
		Scenario second = given.get();

		TimelineDto firstPlan = engine(EngineRuleProperties.defaults()).plan(first.input(), first.matrix());
		TimelineDto secondPlan = engine(EngineRuleProperties.defaults()).plan(second.input(), second.matrix());

		assertThat(firstPlan.slots()).hasSize(first.expectedSlots());
		assertThat(secondPlan).isEqualTo(firstPlan);
	}

	// ---- AC-DT2 ----

	@Test
	@DisplayName("AC-DT2: AC-ME2 Given 을 카테고리 간 순서만 바꾼 두 순열로 계획해도 equals (삽입 포함)")
	void acDt2_crossCategoryInputOrderDoesNotMatter() {
		List<PlaceCandidateDto> first = List.of(s1(), f2(), e1(), f1(), t60());
		List<PlaceCandidateDto> second = List.of(e1(), f2(), s1(), f1(), t60());

		TimelineDto firstPlan = engine().plan(
				inputWith(first, END_LATE, null, null), uniformMatrix(first));
		TimelineDto secondPlan = engine().plan(
				inputWith(second, END_LATE, null, null), uniformMatrix(second));

		assertThat(refIds(firstPlan)).contains(F2_ID);
		assertThat(secondPlan).isEqualTo(firstPlan);
	}

	// ---- AC-DT3 ----

	private static TimelineDto planWithTiedFood(List<PlaceCandidateDto> candidates) {
		return engine().plan(inputWith(candidates, END_LATE, null, null), uniformMatrix(candidates));
	}

	@Test
	@DisplayName("AC-DT3: F2·F3'(점수 동점) 입력 순서가 [F2, F3'] 이면 삽입 FOOD 는 F2(id 12)")
	void acDt3_tieGoesToEarlierInputF2() {
		PlaceCandidateDto tied = food(F3_ID, 0.7);
		List<PlaceCandidateDto> candidates = List.of(s1(), f2(), e1(), f1(), t60(), tied);

		TimelineDto timeline = planWithTiedFood(candidates);

		assertThat(refIds(timeline)).containsExactly(1L, F1_ID, F2_ID, 21L, 31L);
		assertThat(schedule(timeline)).isEqualTo(ME2_INSERTED);
	}

	@Test
	@DisplayName("AC-DT3: 입력 순서를 [F3', F2] 로 바꾸면 삽입 FOOD 는 F3'(id 13), 시각은 같다")
	void acDt3_tieGoesToEarlierInputF3() {
		PlaceCandidateDto tied = food(F3_ID, 0.7);
		List<PlaceCandidateDto> candidates = List.of(s1(), tied, e1(), f1(), t60(), f2());

		TimelineDto timeline = planWithTiedFood(candidates);

		assertThat(refIds(timeline)).containsExactly(1L, F1_ID, F3_ID, 21L, 31L);
		assertThat(schedule(timeline)).containsExactly(
				"1 09:10~10:10", "11 10:20~11:20", "13 11:30~12:30", "21 12:40~13:40", "31 13:50~15:20");
	}

	// ---- AC-DT4 ----

	private static final String ME2_NAME = "AC-ME2";

	/** 시나리오 이름에 맞는 Given 을 주어진 START·END(오프셋 포함)로 계획한다. */
	private static TimelineDto planWithOffset(String scenario, OffsetDateTime start, OffsetDateTime end) {
		return switch (scenario) {
			case ME2_NAME -> {
				List<PlaceCandidateDto> candidates = mealCandidates();
				yield engine().plan(inputWith(candidates, start, end, null, null), uniformMatrix(candidates));
			}
			case "AC-ST1" -> {
				List<PlaceCandidateDto> candidates = staminaCandidates();
				yield engine().plan(inputWith(candidates, start, end, StaminaLevel.LIGHT, null),
						uniformMatrix(candidates));
			}
			default -> engine().plan(inputWith(b0Candidates(), start, end, null, 30), b0Matrix());
		};
	}

	private static List<String> expectedSchedule(String scenario) {
		return switch (scenario) {
			case ME2_NAME -> ME2_INSERTED;
			case "AC-ST1" -> ST1_REDUCED;
			default -> List.of("1 09:10~10:40", "11 11:20~12:20", "21 13:00~14:00");
		};
	}

	private static String expectedReturn(String scenario) {
		return switch (scenario) {
			case ME2_NAME -> "15:30";
			case "AC-ST1" -> "14:20";
			default -> "14:10";
		};
	}

	@ParameterizedTest(name = "AC-DT4: {0} Given 을 START {1} 로 계획하면 모든 시각의 오프셋이 START 와 같고 벽시계는 +09:00 결과와 같다")
	@MethodSource("offsetCases")
	void acDt4_offsetIsKeptAndWindowsUseStartWallClock(String scenario, String startText, String endText) {
		OffsetDateTime start = OffsetDateTime.parse(startText);
		OffsetDateTime end = OffsetDateTime.parse(endText);

		TimelineDto timeline = planWithOffset(scenario, start, end);

		assertThat(schedule(timeline)).isEqualTo(expectedSchedule(scenario));
		assertThat(EngineFixtures.hhmm(timeline.returnArrival())).isEqualTo(expectedReturn(scenario));
		List<OffsetDateTime> times = new ArrayList<>();
		times.add(timeline.departure());
		times.add(timeline.returnArrival());
		for (TimelineSlotDto slot : timeline.slots()) {
			times.add(slot.arrival());
			times.add(slot.departure());
		}
		assertThat(times).extracting(OffsetDateTime::getOffset).containsOnly(start.getOffset());
	}

	static Stream<Arguments> offsetCases() {
		String kstStart = "2026-10-10T09:00:00+09:00";
		String utcStart = "2026-10-10T09:00:00Z";
		return Stream.of(
				Arguments.of(ME2_NAME, kstStart, "2026-10-10T23:59:00+09:00"),
				Arguments.of(ME2_NAME, utcStart, "2026-10-10T23:59:00Z"),
				Arguments.of("AC-ST1", kstStart, "2026-10-10T23:59:00+09:00"),
				Arguments.of("AC-ST1", utcStart, "2026-10-10T23:59:00Z"),
				Arguments.of("AC-RE2", kstStart, "2026-10-10T18:00:00+09:00"),
				Arguments.of("AC-RE2", utcStart, "2026-10-10T18:00:00Z"));
	}

	// ---- AC-DT5 ----

	@Test
	@DisplayName("AC-DT5: 삽입으로 바뀐 구간도 새 구간의 estimated 를 그대로 옮긴다 (slot [false,true,true,false,false])")
	void acDt5_estimatedFlagsFollowInsertedLegs() {
		List<PlaceCandidateDto> candidates = mealCandidates();
		TravelTimeMatrix matrix = uniformMatrix(candidates)
				.with(f1().point(), f2().point(), route(10, true))
				.with(f2().point(), s1().point(), route(10, true))
				.with(f1().point(), s1().point(), route(10, true));

		TimelineDto timeline = engine().plan(
				inputWith(candidates, END_LATE, null, null), matrix);

		assertThat(refIds(timeline)).containsExactly(1L, F1_ID, F2_ID, 21L, 31L);
		assertThat(travelEstimates(timeline)).containsExactly(false, true, true, false, false);
		assertThat(timeline.originTravelEstimated()).isFalse();
		assertThat(timeline.returnTravelEstimated()).isFalse();
	}
}
