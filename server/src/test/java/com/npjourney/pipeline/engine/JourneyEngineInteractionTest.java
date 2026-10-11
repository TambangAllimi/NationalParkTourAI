package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.END_LATE;
import static com.npjourney.pipeline.engine.EngineFixtures.F1_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.F2_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.F3_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.ME2_BASE;
import static com.npjourney.pipeline.engine.EngineFixtures.S2_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.ST1_REDUCED;
import static com.npjourney.pipeline.engine.EngineFixtures.T1_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.at;
import static com.npjourney.pipeline.engine.EngineFixtures.deadlineReplacementCandidates;
import static com.npjourney.pipeline.engine.EngineFixtures.deadlineReplacementMatrix;
import static com.npjourney.pipeline.engine.EngineFixtures.dinnerCandidates;
import static com.npjourney.pipeline.engine.EngineFixtures.engine;
import static com.npjourney.pipeline.engine.EngineFixtures.inputWith;
import static com.npjourney.pipeline.engine.EngineFixtures.mealCandidates;
import static com.npjourney.pipeline.engine.EngineFixtures.refIds;
import static com.npjourney.pipeline.engine.EngineFixtures.rulesWithWindows;
import static com.npjourney.pipeline.engine.EngineFixtures.schedule;
import static com.npjourney.pipeline.engine.EngineFixtures.staminaCandidates;
import static com.npjourney.pipeline.engine.EngineFixtures.stays;
import static com.npjourney.pipeline.engine.EngineFixtures.uniformMatrix;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("JourneyEngine 규칙 간 우선순위·상호작용 (AC-PR1~PR8)")
class JourneyEngineInteractionTest {

	private static TimelineDto planStamina(OffsetDateTime end, StaminaLevel level) {
		List<PlaceCandidateDto> candidates = staminaCandidates();
		return engine().plan(inputWith(candidates, end, level, null), uniformMatrix(candidates));
	}

	private static TimelineDto planMeal(OffsetDateTime end, StaminaLevel level, Integer restMin) {
		List<PlaceCandidateDto> candidates = mealCandidates();
		return engine().plan(inputWith(candidates, end, level, restMin), uniformMatrix(candidates));
	}

	private static TimelineDto planDinner(JourneyEngine engine, OffsetDateTime end, StaminaLevel level) {
		List<PlaceCandidateDto> candidates = dinnerCandidates();
		return engine.plan(inputWith(candidates, at("13:00"), end, level, null), uniformMatrix(candidates));
	}

	/** 슬롯을 "refId:stayMin" 으로 바꾸되 삽입된 FOOD(ids)는 뺀다. */
	private static List<String> keptVisits(TimelineDto timeline, Set<Long> insertedIds) {
		return timeline.slots().stream()
				.filter(slot -> !insertedIds.contains(slot.placeRefId()))
				.map(slot -> slot.placeRefId() + ":" + slot.stayMin())
				.toList();
	}

	// ---- AC-PR1 ----

	@Test
	@DisplayName("AC-PR1: NORMAL·END 14:20 — 마감 초과에는 체류 축소 없이 L1·C1·E1 을 제거한다 ([T1,F1,S1], stay [90,60,60], 귀가 13:10)")
	void acPr1_deadlineOverrunDropsVisitsWithoutReducingStays() {
		TimelineDto timeline = planStamina(at("14:20"), StaminaLevel.NORMAL);

		assertThat(refIds(timeline)).containsExactly(T1_ID, F1_ID, 21L);
		assertThat(stays(timeline)).containsExactly(90, 60, 60);
		assertThat(timeline.returnArrival()).isEqualTo(at("13:10"));
	}

	// ---- AC-PR2 ----

	@Test
	@DisplayName("AC-PR2: LIGHT·END 14:20 — 체력 축소 결과의 귀가(14:20)가 마감과 같아 6곳을 유지한다")
	void acPr2_staminaReductionRescuesDeadline() {
		TimelineDto timeline = planStamina(at("14:20"), StaminaLevel.LIGHT);

		assertThat(timeline.slots()).hasSize(6);
		assertThat(stays(timeline)).containsExactly(90, 50, 30, 60, 20, 0);
		assertThat(schedule(timeline)).isEqualTo(ST1_REDUCED);
		assertThat(timeline.returnArrival()).isEqualTo(at("14:20"));
	}

	// ---- AC-PR3 ----

	@Test
	@DisplayName("AC-PR3: LIGHT·END 14:19 — 6·5·4곳 모두 축소해도 14:20 이라 마감을 못 맞춰 제거 ([T1,F1,S1], 축소 없음)")
	void acPr3_reductionStillMissingDeadlineFallsBackToRemoval() {
		TimelineDto timeline = planStamina(at("14:19"), StaminaLevel.LIGHT);

		assertThat(refIds(timeline)).containsExactly(T1_ID, F1_ID, 21L);
		assertThat(stays(timeline)).containsExactly(90, 60, 60);
		assertThat(timeline.returnArrival()).isEqualTo(at("13:10"));
	}

	// ---- AC-PR4 ----

	private static TimelineDto planPr4(StaminaLevel level) {
		List<PlaceCandidateDto> candidates = deadlineReplacementCandidates();
		return engine().plan(inputWith(candidates, at("13:35"), level, null),
				deadlineReplacementMatrix(candidates));
	}

	@Test
	@DisplayName("AC-PR4(i): NORMAL — 교체 후보 S2 의 구간 32 ≤ 60 이라 S1 을 S2 로 교체 (S2 12:22~13:22, 귀가 13:24)")
	void acPr4_normalReplacesWithSecondCandidate() {
		TimelineDto timeline = planPr4(StaminaLevel.NORMAL);

		assertThat(refIds(timeline)).containsExactly(T1_ID, F1_ID, S2_ID);
		assertThat(schedule(timeline)).containsExactly("1 09:10~10:40", "11 10:50~11:50", "22 12:22~13:22");
		assertThat(timeline.returnArrival()).isEqualTo(at("13:24"));
	}

	@Test
	@DisplayName("AC-PR4(ii): LIGHT — 구간 32 > 30 이라 S2 를 건너뛰고 S1 을 제거한다 ([T1,F1], 귀가 12:00)")
	void acPr4_lightSkipsReplacementOverLegLimitAndDropsVisit() {
		TimelineDto timeline = planPr4(StaminaLevel.LIGHT);

		assertThat(refIds(timeline)).containsExactly(T1_ID, F1_ID);
		assertThat(schedule(timeline)).containsExactly("1 09:10~10:40", "11 10:50~11:50");
		assertThat(timeline.returnArrival()).isEqualTo(at("12:00"));
	}

	// ---- AC-PR5 ----

	@Test
	@DisplayName("AC-PR5: AC-ME2 — 삽입 전 결과의 장소·순서·stayMin 이 그대로 있고(F2 만 추가), 삽입 슬롯 stay 는 후보 체류(60)")
	void acPr5_insertionKeepsBaseVisitsUntouchedForMeal() {
		List<PlaceCandidateDto> candidates = mealCandidates();
		TravelTimeMatrix matrix = uniformMatrix(candidates);
		PlanInputDto input = inputWith(candidates, END_LATE, null, null);

		TimelineDto base = engine(rulesWithWindows(List.of())).plan(input, matrix);
		TimelineDto inserted = engine().plan(input, matrix);

		assertThat(schedule(base)).isEqualTo(ME2_BASE);
		assertThat(keptVisits(inserted, Set.of(F2_ID))).isEqualTo(keptVisits(base, Set.of()));
		assertThat(inserted.slots()).filteredOn(slot -> slot.placeRefId() == F2_ID)
				.extracting(TimelineSlotDto::stayMin).containsExactly(60);
	}

	@Test
	@DisplayName("AC-PR5: AC-ME7(ACTIVE) — F2·F3 를 빼면 삽입 전 [T1,F1,S1,E1,C1] 과 정확히 일치, 삽입 슬롯 stay 는 60")
	void acPr5_insertionKeepsBaseVisitsUntouchedForLunchAndDinner() {
		JourneyEngine mealsOff = engine(rulesWithWindows(List.of()));

		TimelineDto base = planDinner(mealsOff, at("23:00"), StaminaLevel.ACTIVE);
		TimelineDto inserted = planDinner(engine(), at("23:00"), StaminaLevel.ACTIVE);

		assertThat(refIds(base)).containsExactly(T1_ID, F1_ID, 21L, 31L, 41L);
		assertThat(keptVisits(inserted, Set.of(F2_ID, F3_ID))).isEqualTo(keptVisits(base, Set.of()));
		assertThat(inserted.slots()).filteredOn(slot -> Set.of(F2_ID, F3_ID).contains(slot.placeRefId()))
				.extracting(TimelineSlotDto::stayMin).containsExactly(60, 60);
	}

	// ---- AC-PR6 ----

	@Test
	@DisplayName("AC-PR6: restMin=15 — F1 이 10:35~11:35 로 점심에 걸려 삽입이 필요 없다 (F2 미사용, 귀가 15:05)")
	void acPr6_restShiftMakesFoodCoverLunchSoNoInsertion() {
		TimelineDto timeline = planMeal(END_LATE, null, 15);

		assertThat(schedule(timeline)).containsExactly(
				"1 09:10~10:10", "11 10:35~11:35", "21 12:00~13:00", "31 13:25~14:55");
		assertThat(timeline.returnArrival()).isEqualTo(at("15:05"));
		assertThat(refIds(timeline)).doesNotContain(F2_ID);
	}

	// ---- AC-PR7 ----

	@Test
	@DisplayName("AC-PR7: restMin=5 — 삽입 결과에도 휴식이 들어간다 (F2 11:40~12:40, 귀가 15:50)")
	void acPr7_insertedPlanIncludesRest() {
		TimelineDto timeline = planMeal(END_LATE, null, 5);

		assertThat(refIds(timeline)).containsExactly(T1_ID, F1_ID, F2_ID, 21L, 31L);
		assertThat(schedule(timeline)).containsExactly(
				"1 09:10~10:10", "11 10:25~11:25", "12 11:40~12:40", "21 12:55~13:55", "31 14:10~15:40");
		assertThat(timeline.returnArrival()).isEqualTo(at("15:50"));
	}

	// ---- AC-PR8 ----

	@Test
	@DisplayName("AC-PR8: ACTIVE·END 21:25 — 점심 삽입(귀가 20:20)은 수용, 저녁 삽입(귀가 21:30 > 21:25)은 폐기 ([F2,T1,F1,S1,E1,C1])")
	void acPr8_stageOrderLunchAcceptedThenDinnerDiscarded() {
		TimelineDto timeline = planDinner(engine(), at("21:25"), StaminaLevel.ACTIVE);

		assertThat(refIds(timeline)).containsExactly(F2_ID, T1_ID, F1_ID, 21L, 31L, 41L);
		assertThat(timeline.returnArrival()).isEqualTo(at("20:20"));
		assertThat(refIds(timeline)).doesNotContain(F3_ID);
	}
}
