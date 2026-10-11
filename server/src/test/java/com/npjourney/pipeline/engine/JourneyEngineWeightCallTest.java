package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.END_LATE;
import static com.npjourney.pipeline.engine.EngineFixtures.F1_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.F2_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.T1_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.at;
import static com.npjourney.pipeline.engine.EngineFixtures.engine;
import static com.npjourney.pipeline.engine.EngineFixtures.inputWith;
import static com.npjourney.pipeline.engine.EngineFixtures.mealCandidates;
import static com.npjourney.pipeline.engine.EngineFixtures.refIds;
import static com.npjourney.pipeline.engine.EngineFixtures.replacementCandidates;
import static com.npjourney.pipeline.engine.EngineFixtures.rulesWithLimit;
import static com.npjourney.pipeline.engine.EngineFixtures.schedule;
import static com.npjourney.pipeline.engine.EngineFixtures.staminaCandidates;
import static com.npjourney.pipeline.engine.EngineFixtures.uniformMatrix;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.engine.EngineFixtures.RecordingWeights;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("JourneyEngine weightOf 호출 — 후보당 1회, 새 규칙이 재점수화하지 않음 (AC-WG1~WG4)")
class JourneyEngineWeightCallTest {

	@Test
	@DisplayName("AC-WG1: 식사 삽입이 일어나도 weightOf 는 입력 순서대로 후보당 1회, 총 5회")
	void acWg1_insertionAddsNoWeightCalls() {
		RecordingWeights weights = RecordingWeights.neutral();
		List<PlaceCandidateDto> candidates = mealCandidates();

		TimelineDto timeline = engine(weights).plan(
				inputWith(candidates, END_LATE, null, null), uniformMatrix(candidates));

		assertThat(refIds(timeline)).contains(F2_ID);
		assertThat(weights.calls()).containsExactly(
				"LOCAL_POI:21", "LOCAL_POI:12", "LOCAL_POI:31", "LOCAL_POI:11", "PARK_COURSE:1");
	}

	@Test
	@DisplayName("AC-WG2: 체류 축소와 후보 교체가 일어나도 weightOf 는 입력 순서대로 후보당 1회, 총 4회")
	void acWg2_reductionAndReplacementAddNoWeightCalls() {
		RecordingWeights weights = RecordingWeights.neutral();
		List<PlaceCandidateDto> candidates = replacementCandidates();
		JourneyEngine engine = engine(weights, rulesWithLimit(StaminaLevel.LIGHT, 30, 130));

		TimelineDto timeline = engine.plan(
				inputWith(candidates, END_LATE, StaminaLevel.LIGHT, null), uniformMatrix(candidates));

		assertThat(refIds(timeline)).containsExactly(T1_ID, F1_ID, 22L);
		assertThat(weights.calls()).containsExactly(
				"PARK_COURSE:1", "LOCAL_POI:11", "LOCAL_POI:21", "LOCAL_POI:22");
	}

	@Test
	@DisplayName("AC-WG3: 삽입은 가중 순위를 따른다 — F2 가중 2.0 이면 기본 FOOD 는 F2, 삽입은 F1 (id [1,12,11,21,31], 호출 5회)")
	void acWg3_insertionFollowsWeightedRanking() {
		RecordingWeights weights = new RecordingWeights(Map.of(F2_ID, 2.0));
		List<PlaceCandidateDto> candidates = mealCandidates();

		TimelineDto timeline = engine(weights).plan(
				inputWith(candidates, END_LATE, null, null), uniformMatrix(candidates));

		assertThat(refIds(timeline)).containsExactly(1L, 12L, 11L, 21L, 31L);
		assertThat(schedule(timeline)).containsExactly(
				"1 09:10~10:10", "12 10:20~11:20", "11 11:30~12:30", "21 12:40~13:40", "31 13:50~15:20");
		assertThat(weights.calls()).hasSize(5);
	}

	@Test
	@DisplayName("AC-WG4: 삽입 폐기(AC-ME8 Given)에서도 호출 수는 후보 수 5 와 같다")
	void acWg4_discardedInsertionKeepsCallCountEqualToCandidates() {
		RecordingWeights weights = RecordingWeights.neutral();
		List<PlaceCandidateDto> candidates = mealCandidates();

		engine(weights).plan(inputWith(candidates, at("15:00"), null, null), uniformMatrix(candidates));

		assertThat(weights.calls()).hasSize(candidates.size());
	}

	@Test
	@DisplayName("AC-WG4: 반복 제거(AC-PR3 Given)에서도 호출 수는 후보 수 6 과 같다")
	void acWg4_repeatedRemovalKeepsCallCountEqualToCandidates() {
		RecordingWeights weights = RecordingWeights.neutral();
		List<PlaceCandidateDto> candidates = staminaCandidates();

		TimelineDto timeline = engine(weights).plan(
				inputWith(candidates, at("14:19"), StaminaLevel.LIGHT, null), uniformMatrix(candidates));

		assertThat(timeline.slots()).hasSize(3);
		assertThat(weights.calls()).hasSize(candidates.size());
	}
}
