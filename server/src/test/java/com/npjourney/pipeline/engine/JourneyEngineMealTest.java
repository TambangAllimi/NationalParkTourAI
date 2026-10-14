package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.B0_SCHEDULE;
import static com.npjourney.pipeline.engine.EngineFixtures.END;
import static com.npjourney.pipeline.engine.EngineFixtures.END_LATE;
import static com.npjourney.pipeline.engine.EngineFixtures.F1_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.F2_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.F3_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.ME2_BASE;
import static com.npjourney.pipeline.engine.EngineFixtures.ME2_INSERTED;
import static com.npjourney.pipeline.engine.EngineFixtures.O;
import static com.npjourney.pipeline.engine.EngineFixtures.T1_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.at;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Candidates;
import static com.npjourney.pipeline.engine.EngineFixtures.dinnerCandidates;
import static com.npjourney.pipeline.engine.EngineFixtures.e1;
import static com.npjourney.pipeline.engine.EngineFixtures.engine;
import static com.npjourney.pipeline.engine.EngineFixtures.f1;
import static com.npjourney.pipeline.engine.EngineFixtures.f2;
import static com.npjourney.pipeline.engine.EngineFixtures.f3;
import static com.npjourney.pipeline.engine.EngineFixtures.inputWith;
import static com.npjourney.pipeline.engine.EngineFixtures.mealCandidates;
import static com.npjourney.pipeline.engine.EngineFixtures.poi;
import static com.npjourney.pipeline.engine.EngineFixtures.refIds;
import static com.npjourney.pipeline.engine.EngineFixtures.refIdsOf;
import static com.npjourney.pipeline.engine.EngineFixtures.rulesWithLimit;
import static com.npjourney.pipeline.engine.EngineFixtures.rulesWithWindows;
import static com.npjourney.pipeline.engine.EngineFixtures.s1;
import static com.npjourney.pipeline.engine.EngineFixtures.schedule;
import static com.npjourney.pipeline.engine.EngineFixtures.stays;
import static com.npjourney.pipeline.engine.EngineFixtures.t1;
import static com.npjourney.pipeline.engine.EngineFixtures.t60;
import static com.npjourney.pipeline.engine.EngineFixtures.tourMinutes;
import static com.npjourney.pipeline.engine.EngineFixtures.travelsToNext;
import static com.npjourney.pipeline.engine.EngineFixtures.uniformMatrix;
import static com.npjourney.pipeline.engine.EngineFixtures.withLeg;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.engine.EngineRuleProperties.MealWindow;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("JourneyEngine 식사시간대 끼워 넣기 (AC-ME1~ME9, ME12~ME14, AC-CF5 동작)")
class JourneyEngineMealTest {

	private static TimelineDto plan(List<PlaceCandidateDto> candidates, OffsetDateTime end,
			StaminaLevel level, Integer restMin) {
		return engine().plan(inputWith(candidates, end, level, restMin), uniformMatrix(candidates));
	}

	private static TimelineDto planDinner(StaminaLevel level) {
		List<PlaceCandidateDto> candidates = dinnerCandidates();
		return engine().plan(inputWith(candidates, at("13:00"), at("23:00"), level, null), uniformMatrix(candidates));
	}

	// ---- AC-ME1 ----

	@Test
	@DisplayName("AC-ME1: B0 END 18:00 — F1 10:50~11:50 이 점심에 걸려 삽입 없음, engine-1 AC-T1 표와 equals")
	void acMe1_coveredLunchLeavesB0Unchanged() {
		TimelineDto timeline = plan(b0Candidates(), END, null, null);

		assertThat(schedule(timeline)).isEqualTo(B0_SCHEDULE);
		assertThat(timeline.returnArrival()).isEqualTo(at("13:10"));
		assertThat(timeline).isEqualTo(
				engine(rulesWithWindows(List.of())).plan(inputWith(b0Candidates(), END, null, null),
						uniformMatrix(b0Candidates())));
	}

	@Test
	@DisplayName("AC-ME1: [T90,F1,F2,S1] END 18:00 — FOOD 슬롯은 F1 하나, 3슬롯 (저녁은 끼울 위치가 없다)")
	void acMe1_secondFoodIsNotAddedWhenLunchCovered() {
		List<PlaceCandidateDto> candidates = List.of(t1(), f1(), f2(), s1());

		TimelineDto timeline = plan(candidates, END, null, null);

		assertThat(timeline.slots()).hasSize(3);
		assertThat(refIdsOf(timeline, PlaceCategory.FOOD)).containsExactly(F1_ID);
	}

	// ---- AC-ME2 ----

	@Test
	@DisplayName("AC-ME2: 점심에 안 걸린 일정에 F2 를 창 중점에 가까운 위치 2 에 끼운다 (F1 뒤, S1 앞)")
	void acMe2_insertsUnusedFoodAtBestPosition() {
		TimelineDto timeline = plan(mealCandidates(), END_LATE, null, null);

		assertThat(refIds(timeline)).containsExactly(T1_ID, F1_ID, F2_ID, 21L, 31L);
		assertThat(schedule(timeline)).isEqualTo(ME2_INSERTED);
		assertThat(stays(timeline)).containsExactly(60, 60, 60, 60, 90);
		assertThat(travelsToNext(timeline)).containsExactly(10, 10, 10, 10, null);
	}

	@Test
	@DisplayName("AC-ME2: 삽입 결과의 origin·return 이동 10분, returnArrival 15:30, seqNo 1..5")
	void acMe2_headerAndSeqNoAreRenumbered() {
		TimelineDto timeline = plan(mealCandidates(), END_LATE, null, null);

		assertThat(timeline.originTravelMin()).isEqualTo(10);
		assertThat(timeline.returnTravelMin()).isEqualTo(10);
		assertThat(timeline.returnArrival()).isEqualTo(at("15:30"));
		assertThat(timeline.slots()).extracting(TimelineSlotDto::seqNo).containsExactly(1, 2, 3, 4, 5);
	}

	// ---- AC-ME3 ----

	@Test
	@DisplayName("AC-ME3: 14:00 출발이면 점심은 대상이 아니고, 저녁 창 중점에 가까운 맨 끝(위치 3)에 F2 를 끼운다")
	void acMe3_dinnerInsertedAndLunchNotApplicable() {
		List<PlaceCandidateDto> candidates = List.of(s1(), f2(), f1(), t1());

		TimelineDto timeline = engine().plan(
				inputWith(candidates, at("14:00"), at("22:00"), null, null), uniformMatrix(candidates));

		assertThat(refIds(timeline)).containsExactly(T1_ID, F1_ID, 21L, F2_ID);
		assertThat(schedule(timeline)).containsExactly(
				"1 14:10~15:40", "11 15:50~16:50", "21 17:00~18:00", "12 18:10~19:10");
		assertThat(timeline.returnArrival()).isEqualTo(at("19:20"));
	}

	// ---- AC-ME4 ----

	@Test
	@DisplayName("AC-ME4: 쓰지 않은 FOOD 가 없으면 삽입 없이 예외도 없다 (FOOD 슬롯 1개)")
	void acMe4_noUnusedFoodMeansNoInsertion() {
		List<PlaceCandidateDto> candidates = List.of(s1(), e1(), f1(), t60());

		TimelineDto timeline = plan(candidates, END_LATE, null, null);

		assertThat(schedule(timeline)).isEqualTo(ME2_BASE);
		assertThat(timeline.returnArrival()).isEqualTo(at("14:20"));
		assertThat(refIdsOf(timeline, PlaceCategory.FOOD)).containsExactly(F1_ID);
	}

	// ---- AC-ME5 ----

	@Test
	@DisplayName("AC-ME5: 창과 겹치지 않는 09:00~11:00 일정은 대상이 아니라 FOOD 를 끼우지 않는다 ([T1] 만 남음)")
	void acMe5_scheduleOutsideWindowsIsNotApplicable() {
		List<PlaceCandidateDto> candidates = List.of(t1(), f1(), f2(), s1());

		TimelineDto timeline = plan(candidates, at("11:00"), null, null);

		assertThat(refIds(timeline)).containsExactly(T1_ID);
		assertThat(schedule(timeline)).containsExactly("1 09:10~10:40");
		assertThat(timeline.returnArrival()).isEqualTo(at("10:50"));
	}

	// ---- AC-ME6 ----

	@Test
	@DisplayName("AC-ME6: 창당 최대 1곳 — F3 가 더 있어도 F2 하나만 끼운다 (동률은 순위 앞 F2)")
	void acMe6_atMostOneInsertionPerWindow() {
		List<PlaceCandidateDto> candidates = new ArrayList<>(mealCandidates());
		candidates.add(f3());

		TimelineDto timeline = plan(candidates, END_LATE, null, null);

		assertThat(refIdsOf(timeline, PlaceCategory.FOOD)).containsExactly(F1_ID, F2_ID);
		assertThat(refIds(timeline)).doesNotContain(F3_ID);
		assertThat(schedule(timeline)).isEqualTo(ME2_INSERTED);
		assertThat(timeline.returnArrival()).isEqualTo(at("15:30"));
	}

	// ---- AC-ME7 ----

	@Test
	@DisplayName("AC-ME7(i): ACTIVE — 점심(위치 0, F2)과 저녁(위치 4, F3)을 모두 끼우고 뒤 방문이 밀린다")
	void acMe7_activeInsertsLunchThenDinner() {
		TimelineDto timeline = planDinner(StaminaLevel.ACTIVE);

		assertThat(refIds(timeline)).containsExactly(F2_ID, T1_ID, F1_ID, 21L, F3_ID, 31L, 41L);
		assertThat(schedule(timeline)).containsExactly(
				"12 13:10~14:10", "1 14:20~15:20", "11 15:30~16:30", "21 16:40~17:40",
				"13 17:50~18:50", "31 19:00~20:30", "41 20:40~21:20");
		assertThat(timeline.returnArrival()).isEqualTo(at("21:30"));
		assertThat(tourMinutes(timeline)).isEqualTo(490);
	}

	@Test
	@DisplayName("AC-ME7(ii): null(NORMAL 480) — 점심 삽입은 탐방 420 으로 수용, 저녁 삽입은 490 > 480 이라 폐기")
	void acMe7_normalDiscardsDinnerOverTourLimit() {
		TimelineDto timeline = planDinner(null);

		assertThat(refIds(timeline)).containsExactly(F2_ID, T1_ID, F1_ID, 21L, 31L, 41L);
		assertThat(schedule(timeline)).containsExactly(
				"12 13:10~14:10", "1 14:20~15:20", "11 15:30~16:30", "21 16:40~17:40",
				"31 17:50~19:20", "41 19:30~20:10");
		assertThat(timeline.returnArrival()).isEqualTo(at("20:20"));
	}

	// ---- AC-ME8 ----

	@Test
	@DisplayName("AC-ME8: 삽입하면 귀가 15:30 > 마감 15:00 이라 폐기하고 기본 결과를 그대로 둔다")
	void acMe8_insertionBeyondDeadlineIsDiscarded() {
		TimelineDto timeline = plan(mealCandidates(), at("15:00"), null, null);

		assertThat(schedule(timeline)).isEqualTo(ME2_BASE);
		assertThat(timeline.returnArrival()).isEqualTo(at("14:20"));
		assertThat(refIds(timeline)).doesNotContain(F2_ID);
	}

	// ---- AC-ME9 ----

	@Test
	@DisplayName("AC-ME9: LIGHT — 기본 탐방 300(상한과 같음, 축소 없음), 삽입은 370 > 300 이라 폐기")
	void acMe9_insertionOverStaminaLimitIsDiscarded() {
		TimelineDto timeline = plan(mealCandidates(), END_LATE, StaminaLevel.LIGHT, null);

		assertThat(schedule(timeline)).isEqualTo(ME2_BASE);
		assertThat(stays(timeline)).containsExactly(60, 60, 60, 90);
		assertThat(tourMinutes(timeline)).isEqualTo(300);
		assertThat(timeline.returnArrival()).isEqualTo(at("14:20"));
	}

	// ---- AC-ME12 ----

	@Test
	@DisplayName("AC-ME12: mealWindows=List.of() 이면 식사 규칙을 끈다 — 삽입 없음 (AC-ME4 시각)")
	void acMe12_emptyWindowsTurnMealRuleOff() {
		List<PlaceCandidateDto> candidates = mealCandidates();

		TimelineDto timeline = engine(rulesWithWindows(List.of())).plan(
				inputWith(candidates, END_LATE, null, null), uniformMatrix(candidates));

		assertThat(schedule(timeline)).isEqualTo(ME2_BASE);
		assertThat(refIds(timeline)).doesNotContain(F2_ID);
	}

	// ---- AC-ME13 ----

	@Test
	@DisplayName("AC-ME13: 모든 방문이 제거된 빈 일정에는 식사 규칙을 적용하지 않는다 (slots=[], departure=returnArrival=11:30)")
	void acMe13_emptyPlanGetsNoMealInsertion() {
		PlaceCandidateDto quickFood = poi(F1_ID, PlaceCategory.FOOD, 0.8, 10);
		List<PlaceCandidateDto> candidates = List.of(t1(), quickFood);
		TravelTimeMatrix matrix = withLeg(uniformMatrix(candidates), O, t1().point(), 45);

		TimelineDto timeline = engine().plan(
				inputWith(candidates, at("11:30"), at("12:00"), null, null), matrix);

		assertThat(timeline.slots()).isEmpty();
		assertThat(timeline.departure()).isEqualTo(at("11:30"));
		assertThat(timeline.returnArrival()).isEqualTo(at("11:30"));
	}

	// ---- AC-ME14 ----

	@Test
	@DisplayName("AC-ME14: 삽입 결과 귀가가 마감과 같은 15:30 이면 수용한다 (AC-ME2 결과)")
	void acMe14_insertionEndingExactlyAtDeadlineIsAccepted() {
		TimelineDto timeline = plan(mealCandidates(), at("15:30"), null, null);

		assertThat(schedule(timeline)).isEqualTo(ME2_INSERTED);
		assertThat(timeline.returnArrival()).isEqualTo(at("15:30"));
	}

	@Test
	@DisplayName("AC-ME14: 마감이 1분 앞선 15:29 이면 삽입을 폐기하고 [T1,F1,S1,E1], 귀가 14:20")
	void acMe14_insertionOneMinuteLateIsDiscarded() {
		TimelineDto timeline = plan(mealCandidates(), at("15:29"), null, null);

		assertThat(schedule(timeline)).isEqualTo(ME2_BASE);
		assertThat(timeline.returnArrival()).isEqualTo(at("14:20"));
	}

	// ---- AC-CF5 (동작) ----

	private static final MealWindow NOON = new MealWindow(LocalTime.of(12, 0), LocalTime.of(13, 0));

	@Test
	@DisplayName("AC-CF5: 창 1개([12:00,13:00))만 지정해도 그 창에 맞춰 끼워 넣는다 (AC-ME2 와 같은 결과)")
	void acCf5_singleConfiguredWindowIsApplied() {
		List<PlaceCandidateDto> candidates = mealCandidates();

		TimelineDto timeline = engine(rulesWithWindows(List.of(NOON))).plan(
				inputWith(candidates, END_LATE, null, null), uniformMatrix(candidates));

		assertThat(schedule(timeline)).isEqualTo(ME2_INSERTED);
	}

	@Test
	@DisplayName("AC-CF5: 창 1개([12:00,13:00))만 지정하면 기본 저녁 창은 쓰이지 않는다 (AC-ME3 Given 에서 삽입 없음)")
	void acCf5_defaultDinnerWindowIsNotUsedWhenOnlyNoonConfigured() {
		List<PlaceCandidateDto> candidates = List.of(s1(), f2(), f1(), t1());

		TimelineDto timeline = engine(rulesWithWindows(List.of(NOON))).plan(
				inputWith(candidates, at("14:00"), at("22:00"), null, null), uniformMatrix(candidates));

		assertThat(refIds(timeline)).containsExactly(T1_ID, F1_ID, 21L);
		assertThat(timeline.returnArrival()).isEqualTo(at("18:10"));
	}

	@Test
	@DisplayName("AC-ME9 보강: 삽입 결과 탐방(370)이 LIGHT 상한(370)과 같으면 수용한다 (상한 비교는 이하)")
	void acMe9_insertionTourEqualToLimitIsAccepted() {
		List<PlaceCandidateDto> candidates = mealCandidates();

		TimelineDto timeline = engine(rulesWithLimit(StaminaLevel.LIGHT, 30, 370)).plan(
				inputWith(candidates, END_LATE, StaminaLevel.LIGHT, null), uniformMatrix(candidates));

		assertThat(schedule(timeline)).isEqualTo(ME2_INSERTED);
		assertThat(tourMinutes(timeline)).isEqualTo(370);
	}

	@Test
	@DisplayName("AC-ME9 보강: 삽입 결과 탐방(370)이 상한(369)보다 1분 크면 폐기한다")
	void acMe9_insertionTourOneOverLimitIsDiscarded() {
		List<PlaceCandidateDto> candidates = mealCandidates();

		TimelineDto timeline = engine(rulesWithLimit(StaminaLevel.LIGHT, 30, 369)).plan(
				inputWith(candidates, END_LATE, StaminaLevel.LIGHT, null), uniformMatrix(candidates));

		assertThat(schedule(timeline)).isEqualTo(ME2_BASE);
	}

	// ---- 보강: Handoff 에 AC 가 없는 규칙 경계 (2.5 의 동률 규칙, 7.1.1 의 걸림 경계) ----

	@Test
	@DisplayName("AC-ME2 보강: 두 위치의 창 중점 차이가 같으면(35분) 앞 위치(2)를 고른다 — START 08:55")
	void acMe2_tieOnWindowMidpointGoesToEarlierPosition() {
		List<PlaceCandidateDto> candidates = mealCandidates();

		TimelineDto timeline = engine().plan(
				inputWith(candidates, at("08:55"), END_LATE, null, null), uniformMatrix(candidates));

		assertThat(schedule(timeline)).containsExactly(
				"1 09:05~10:05", "11 10:15~11:15", "12 11:25~12:25", "21 12:35~13:35", "31 13:45~15:15");
		assertThat(timeline.returnArrival()).isEqualTo(at("15:25"));
	}

	@Test
	@DisplayName("AC-ME10 보강: F1 이 정확히 11:30 에 끝나면(경계) 점심에 걸린 것이 아니라 F2 를 끼운다 — restMin=10")
	void acMe10_foodEndingExactlyAtWindowStartDoesNotCoverLunch() {
		List<PlaceCandidateDto> candidates = mealCandidates();

		TimelineDto timeline = engine().plan(
				inputWith(candidates, END_LATE, null, 10), uniformMatrix(candidates));

		assertThat(schedule(timeline)).containsExactly(
				"1 09:10~10:10", "11 10:30~11:30", "12 11:50~12:50", "21 13:10~14:10", "31 14:30~16:00");
		assertThat(timeline.returnArrival()).isEqualTo(at("16:10"));
	}
}
