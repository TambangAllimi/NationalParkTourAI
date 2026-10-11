package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.END;
import static com.npjourney.pipeline.engine.EngineFixtures.END_LATE;
import static com.npjourney.pipeline.engine.EngineFixtures.F1_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.F2_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.F3_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.F4_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.O;
import static com.npjourney.pipeline.engine.EngineFixtures.ST1_FULL;
import static com.npjourney.pipeline.engine.EngineFixtures.ST1_REDUCED;
import static com.npjourney.pipeline.engine.EngineFixtures.START;
import static com.npjourney.pipeline.engine.EngineFixtures.T1_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.at;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Candidates;
import static com.npjourney.pipeline.engine.EngineFixtures.engine;
import static com.npjourney.pipeline.engine.EngineFixtures.f1;
import static com.npjourney.pipeline.engine.EngineFixtures.food;
import static com.npjourney.pipeline.engine.EngineFixtures.inputWith;
import static com.npjourney.pipeline.engine.EngineFixtures.refIds;
import static com.npjourney.pipeline.engine.EngineFixtures.refIdsOf;
import static com.npjourney.pipeline.engine.EngineFixtures.replacementCandidates;
import static com.npjourney.pipeline.engine.EngineFixtures.rulesWithLimit;
import static com.npjourney.pipeline.engine.EngineFixtures.schedule;
import static com.npjourney.pipeline.engine.EngineFixtures.staminaCandidates;
import static com.npjourney.pipeline.engine.EngineFixtures.stays;
import static com.npjourney.pipeline.engine.EngineFixtures.t1;
import static com.npjourney.pipeline.engine.EngineFixtures.tourMinutes;
import static com.npjourney.pipeline.engine.EngineFixtures.travelsToNext;
import static com.npjourney.pipeline.engine.EngineFixtures.uniformMatrix;
import static com.npjourney.pipeline.engine.EngineFixtures.withLeg;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("JourneyEngine 체력 상한·AT-13 (AC-ST1~ST8, AC-AT3~AT4)")
class JourneyEngineStaminaTest {

	private static TimelineDto planStamina(StaminaLevel level) {
		List<PlaceCandidateDto> candidates = staminaCandidates();
		return engine().plan(inputWith(candidates, END_LATE, level, null), uniformMatrix(candidates));
	}

	private static TimelineDto planReplacement(List<PlaceCandidateDto> candidates, TravelTimeMatrix matrix) {
		JourneyEngine engine = engine(rulesWithLimit(StaminaLevel.LIGHT, 30, 130));
		return engine.plan(inputWith(candidates, END_LATE, StaminaLevel.LIGHT, null), matrix);
	}

	// ---- AC-ST1 ----

	@Test
	@DisplayName("AC-ST1: LIGHT 에서 총 탐방 390 > 300 이면 뒤→앞으로 체류를 줄여 6곳을 유지한다 (stayMin [90,50,30,60,20,0])")
	void acSt1_totalTourOverLimitReducesStaysBackToFront() {
		TimelineDto timeline = planStamina(StaminaLevel.LIGHT);

		assertThat(refIds(timeline)).containsExactly(1L, 11L, 21L, 31L, 41L, 51L);
		assertThat(stays(timeline)).containsExactly(90, 50, 30, 60, 20, 0);
		assertThat(schedule(timeline)).isEqualTo(ST1_REDUCED);
		assertThat(timeline.returnArrival()).isEqualTo(at("14:20"));
	}

	@Test
	@DisplayName("AC-ST1: 축소 결과의 탐방 시간은 상한과 같은 300 이고 모든 슬롯에서 departure == arrival + stayMin")
	void acSt1_reducedTourEqualsLimitAndSlotsStayConsistent() {
		TimelineDto timeline = planStamina(StaminaLevel.LIGHT);

		assertThat(timeline.slots()).hasSize(6);
		assertThat(tourMinutes(timeline)).isEqualTo(300);
		for (TimelineSlotDto slot : timeline.slots()) {
			assertThat(slot.departure()).isEqualTo(slot.arrival().plusMinutes(slot.stayMin()));
		}
	}

	// ---- AC-ST2 ----

	@ParameterizedTest(name = "AC-ST2: staminaLevel={0} 이면 상한 안이라 축소 없음 (engine-1 AC-S1 값)")
	@NullSource
	@EnumSource(value = StaminaLevel.class, names = {"NORMAL", "ACTIVE"})
	void acSt2_withinLimitKeepsStays(StaminaLevel level) {
		TimelineDto timeline = planStamina(level);

		assertThat(stays(timeline)).containsExactly(90, 60, 60, 90, 40, 0);
		assertThat(schedule(timeline)).isEqualTo(ST1_FULL);
		assertThat(timeline.returnArrival()).isEqualTo(at("15:50"));
	}

	@Test
	@DisplayName("AC-ST2: null·NORMAL·ACTIVE 세 결과는 서로 equals")
	void acSt2_nullNormalActiveResultsAreEqual() {
		TimelineDto none = planStamina(null);

		assertThat(planStamina(StaminaLevel.NORMAL)).isEqualTo(none);
		assertThat(planStamina(StaminaLevel.ACTIVE)).isEqualTo(none);
	}

	// ---- AC-ST3 ----

	@Test
	@DisplayName("AC-ST3: 축소해도 상한을 못 맞추면 같은 카테고리 다음 순위 후보(S2x)로 교체하고 축소한다")
	void acSt3_replacesCandidateWhenReductionIsNotEnough() {
		List<PlaceCandidateDto> candidates = replacementCandidates();

		TimelineDto timeline = planReplacement(candidates, uniformMatrix(candidates));

		assertThat(refIds(timeline)).containsExactly(1L, 11L, 22L);
		assertThat(stays(timeline)).containsExactly(70, 30, 10);
		assertThat(schedule(timeline)).containsExactly("1 09:10~10:20", "11 10:30~11:00", "22 11:10~11:20");
		assertThat(timeline.returnArrival()).isEqualTo(at("11:30"));
		assertThat(tourMinutes(timeline)).isEqualTo(130);
	}

	// ---- AC-ST4 ----

	@Test
	@DisplayName("AC-ST4: 교체할 후보가 없으면 그 방문을 제외하고 앞 방문(F1)을 축소한다")
	void acSt4_dropsVisitWhenNoReplacementExists() {
		List<PlaceCandidateDto> candidates = List.of(t1(), f1(), EngineFixtures.s1());

		TimelineDto timeline = planReplacement(candidates, uniformMatrix(candidates));

		assertThat(refIds(timeline)).containsExactly(1L, 11L);
		assertThat(stays(timeline)).containsExactly(90, 30);
		assertThat(schedule(timeline)).containsExactly("1 09:10~10:40", "11 10:50~11:20");
		assertThat(timeline.returnArrival()).isEqualTo(at("11:30"));
	}

	// ---- AC-ST5 ----

	private static List<PlaceCandidateDto> foodPoolCandidates() {
		return List.of(t1(), food(F1_ID, 0.9), food(F2_ID, 0.8), food(F3_ID, 0.7), food(F4_ID, 0.6));
	}

	private static TravelTimeMatrix foodPoolMatrix(List<PlaceCandidateDto> candidates) {
		TravelTimeMatrix matrix = uniformMatrix(candidates);
		matrix = withLeg(matrix, t1().point(), candidates.get(1).point(), 40);
		matrix = withLeg(matrix, t1().point(), candidates.get(2).point(), 50);
		matrix = withLeg(matrix, t1().point(), candidates.get(3).point(), 45);
		return withLeg(matrix, t1().point(), candidates.get(4).point(), 20);
	}

	@Test
	@DisplayName("AC-ST5: LIGHT(구간 30)에서 풀 안 F1·F2·F3 가 모두 초과면 풀 밖 F4 를 고른다")
	void acSt5_lightPicksCandidateOutsideOriginalPool() {
		List<PlaceCandidateDto> candidates = foodPoolCandidates();

		TimelineDto timeline = engine().plan(
				inputWith(candidates, END_LATE, StaminaLevel.LIGHT, null), foodPoolMatrix(candidates));

		assertThat(refIdsOf(timeline, PlaceCategory.FOOD)).containsExactly(F4_ID);
		assertThat(schedule(timeline)).containsExactly("1 09:10~10:40", "14 11:00~12:00");
		assertThat(travelsToNext(timeline)).containsExactly(20, null);
		assertThat(timeline.returnArrival()).isEqualTo(at("12:10"));
	}

	@ParameterizedTest(name = "AC-ST5: staminaLevel={0}(구간 60)이면 풀 [F1,F2,F3] 의 최근접 F1")
	@NullSource
	@EnumSource(value = StaminaLevel.class, names = "NORMAL")
	void acSt5_normalKeepsPoolNearest(StaminaLevel level) {
		List<PlaceCandidateDto> candidates = foodPoolCandidates();

		TimelineDto timeline = engine().plan(
				inputWith(candidates, END_LATE, level, null), foodPoolMatrix(candidates));

		assertThat(refIdsOf(timeline, PlaceCategory.FOOD)).containsExactly(F1_ID);
		assertThat(schedule(timeline)).containsExactly("1 09:10~10:40", "11 11:20~12:20");
		assertThat(travelsToNext(timeline)).containsExactly(40, null);
		assertThat(timeline.returnArrival()).isEqualTo(at("12:30"));
	}

	// ---- AC-ST6 ----

	@Test
	@DisplayName("AC-ST6: 후보 전부가 구간 상한을 넘으면 그 카테고리를 제외하고, 식사 삽입도 상한을 존중한다")
	void acSt6_categoryDroppedAndInsertionRespectsLegLimit() {
		List<PlaceCandidateDto> candidates = List.of(t1(), f1());
		TravelTimeMatrix matrix = withLeg(uniformMatrix(candidates), t1().point(), f1().point(), 40);

		TimelineDto timeline = engine().plan(inputWith(candidates, END, StaminaLevel.LIGHT, null), matrix);

		assertThat(refIds(timeline)).containsExactly(T1_ID);
		assertThat(schedule(timeline)).containsExactly("1 09:10~10:40");
		assertThat(timeline.returnArrival()).isEqualTo(at("10:50"));
	}

	// ---- AC-ST7 ----

	@Test
	@DisplayName("AC-ST7: 출발 구간(120)·귀가 구간(100)은 LIGHT 구간 상한 대상이 아니라 3곳이 그대로 남는다")
	void acSt7_originAndReturnLegsAreNotLimited() {
		List<PlaceCandidateDto> candidates = b0Candidates();
		TravelTimeMatrix matrix = withLeg(
				withLeg(uniformMatrix(candidates), O, t1().point(), 120), EngineFixtures.s1().point(), O, 100);

		TimelineDto timeline = engine().plan(inputWith(candidates, END_LATE, StaminaLevel.LIGHT, null), matrix);

		assertThat(timeline.slots()).hasSize(3);
		assertThat(schedule(timeline)).containsExactly("1 11:00~12:30", "11 12:40~13:40", "21 13:50~14:50");
		assertThat(timeline.originTravelMin()).isEqualTo(120);
		assertThat(timeline.returnTravelMin()).isEqualTo(100);
		assertThat(timeline.returnArrival()).isEqualTo(at("16:30"));
	}

	// ---- AC-ST8 ----

	@Test
	@DisplayName("AC-ST8: 구간이 LIGHT 상한과 같은 30분이면 허용한다")
	void acSt8_legEqualToLimitIsAllowed() {
		List<PlaceCandidateDto> candidates = List.of(t1(), f1());
		TravelTimeMatrix matrix = withLeg(uniformMatrix(candidates), t1().point(), f1().point(), 30);

		TimelineDto timeline = engine().plan(inputWith(candidates, END, StaminaLevel.LIGHT, null), matrix);

		assertThat(refIds(timeline)).containsExactly(T1_ID, F1_ID);
		assertThat(schedule(timeline)).containsExactly("1 09:10~10:40", "11 11:10~12:10");
		assertThat(timeline.returnArrival()).isEqualTo(at("12:20"));
	}

	// ---- AC-AT3 ----

	@Test
	@DisplayName("AC-AT3: staminaLevel=null 결과는 NORMAL 결과와 equals 이고 LIGHT 결과와는 다르다 (체류 축소 여부)")
	void acAt3_nullEqualsNormalAndDiffersFromLight() {
		TimelineDto nullResult = planStamina(null);

		assertThat(stays(nullResult)).containsExactly(90, 60, 60, 90, 40, 0);
		assertThat(nullResult).isEqualTo(planStamina(StaminaLevel.NORMAL));
		assertThat(nullResult).isNotEqualTo(planStamina(StaminaLevel.LIGHT));
	}

	// ---- AC-AT4 ----

	@ParameterizedTest(name = "AC-AT4: staminaLevel=null 에서 companion={0} 이어도 동반자를 추정하지 않아 결과가 같다")
	@NullSource
	@ValueSource(strings = {"가족", "혼자"})
	void acAt4_companionIsNotUsedToGuessStamina(String companion) {
		List<PlaceCandidateDto> candidates = staminaCandidates();
		PlanInputDto withCompanion = new PlanInputDto(candidates, O, START, END_LATE, null, null,
				TransportType.PRIVATE_CAR, WalkLevel.NORMAL, null, companion, null);

		TimelineDto result = engine().plan(withCompanion, uniformMatrix(candidates));

		assertThat(stays(result)).containsExactly(90, 60, 60, 90, 40, 0);
		assertThat(result).isEqualTo(planStamina(null));
	}
}
