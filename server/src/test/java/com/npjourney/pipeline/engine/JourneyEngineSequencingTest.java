package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.END;
import static com.npjourney.pipeline.engine.EngineFixtures.END_LATE;
import static com.npjourney.pipeline.engine.EngineFixtures.F1_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.F2_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.F3_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.F4_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.O;
import static com.npjourney.pipeline.engine.EngineFixtures.T2_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.at;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Input;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Matrix;
import static com.npjourney.pipeline.engine.EngineFixtures.c1;
import static com.npjourney.pipeline.engine.EngineFixtures.categories;
import static com.npjourney.pipeline.engine.EngineFixtures.e1;
import static com.npjourney.pipeline.engine.EngineFixtures.engine;
import static com.npjourney.pipeline.engine.EngineFixtures.f1;
import static com.npjourney.pipeline.engine.EngineFixtures.food;
import static com.npjourney.pipeline.engine.EngineFixtures.input;
import static com.npjourney.pipeline.engine.EngineFixtures.l1;
import static com.npjourney.pipeline.engine.EngineFixtures.refIds;
import static com.npjourney.pipeline.engine.EngineFixtures.refIdsOf;
import static com.npjourney.pipeline.engine.EngineFixtures.s1;
import static com.npjourney.pipeline.engine.EngineFixtures.t1;
import static com.npjourney.pipeline.engine.EngineFixtures.t2;
import static com.npjourney.pipeline.engine.EngineFixtures.uniformMatrix;
import static com.npjourney.pipeline.engine.EngineFixtures.withLeg;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.engine.EngineFixtures.RecordingWeights;
import java.util.List;
import java.util.Map;
import java.util.stream.IntStream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("JourneyEngine 순서·선택 (AC-S1~S6, AC-W1~W5)")
class JourneyEngineSequencingTest {

	private static TimelineDto plan(List<PlaceCandidateDto> candidates, TravelTimeMatrix matrix) {
		return engine().plan(input(candidates, END_LATE), matrix);
	}

	private static TimelineDto plan(
			RecordingWeights weights, List<PlaceCandidateDto> candidates, TravelTimeMatrix matrix) {
		return engine(weights).plan(input(candidates, END_LATE), matrix);
	}

	// ---- AC-S1 ----

	@Test
	@DisplayName("AC-S1: 입력이 [L1, C1, E1, S1, F1, T1] 이어도 슬롯은 TRAIL→FOOD→SIGHTSEEING→EXPERIENCE→COMMERCIAL→LODGING")
	void slotsFollowCategoryOrder() {
		List<PlaceCandidateDto> candidates = List.of(l1(), c1(), e1(), s1(), f1(), t1());

		TimelineDto timeline = plan(candidates, uniformMatrix(candidates));

		assertThat(categories(timeline)).containsExactly(
				PlaceCategory.TRAIL, PlaceCategory.FOOD, PlaceCategory.SIGHTSEEING,
				PlaceCategory.EXPERIENCE, PlaceCategory.COMMERCIAL, PlaceCategory.LODGING);
		assertThat(timeline.slots()).extracting(TimelineSlotDto::seqNo)
				.containsExactlyElementsOf(IntStream.rangeClosed(1, 6).boxed().toList());
	}

	// ---- AC-S2 ----

	@Test
	@DisplayName("AC-S2: 카테고리당 1곳만 고르고 후보 없는 카테고리는 생략한다 ([T1, F1, F2, S1] → 3슬롯, FOOD 1개)")
	void onePlacePerCategoryAndMissingCategoriesSkipped() {
		List<PlaceCandidateDto> candidates = List.of(t1(), f1(), food(F2_ID, 0.5), s1());

		TimelineDto timeline = plan(candidates, uniformMatrix(candidates));

		assertThat(categories(timeline)).containsExactly(
				PlaceCategory.TRAIL, PlaceCategory.FOOD, PlaceCategory.SIGHTSEEING);
		assertThat(refIdsOf(timeline, PlaceCategory.FOOD)).hasSize(1);
	}

	// ---- AC-S3 · S4 ----

	private static List<PlaceCandidateDto> s3Candidates() {
		return List.of(t1(), food(F1_ID, 0.9), food(F2_ID, 0.8), food(F3_ID, 0.7));
	}

	private static TravelTimeMatrix s3Matrix(List<PlaceCandidateDto> candidates) {
		TravelTimeMatrix matrix = uniformMatrix(candidates);
		matrix = withLeg(matrix, t1().point(), EngineFixtures.pointOf(F1_ID), 30);
		matrix = withLeg(matrix, t1().point(), EngineFixtures.pointOf(F2_ID), 20);
		return withLeg(matrix, t1().point(), EngineFixtures.pointOf(F3_ID), 5);
	}

	@Test
	@DisplayName("AC-S3: 상위 3곳 안에서는 직전 위치로부터 이동시간이 가장 짧은 F3 을 고른다(점수 3위)")
	void picksNearestWithinPool() {
		List<PlaceCandidateDto> candidates = s3Candidates();

		TimelineDto timeline = plan(candidates, s3Matrix(candidates));

		assertThat(refIdsOf(timeline, PlaceCategory.FOOD)).containsExactly(F3_ID);
	}

	@Test
	@DisplayName("AC-S4: 4위 F4 는 더 가까워도(1분) 풀 밖이라 고르지 않는다 → F3")
	void ignoresCandidatesOutsidePool() {
		List<PlaceCandidateDto> candidates = List.of(
				t1(), food(F1_ID, 0.9), food(F2_ID, 0.8), food(F3_ID, 0.7), food(F4_ID, 0.6));
		TravelTimeMatrix matrix = withLeg(s3Matrix(candidates), t1().point(), EngineFixtures.pointOf(F4_ID), 1);

		TimelineDto timeline = plan(candidates, matrix);

		assertThat(refIdsOf(timeline, PlaceCategory.FOOD)).containsExactly(F3_ID);
	}

	// ---- AC-S5 ----

	@Test
	@DisplayName("AC-S5: 두 번째 카테고리는 출발지가 아니라 직전 장소(T1) 기준 최근접 → F2")
	void nearestIsMeasuredFromPreviousPlace() {
		List<PlaceCandidateDto> candidates = List.of(t1(), food(F2_ID, 0.8), food(F3_ID, 0.7));
		TravelTimeMatrix matrix = uniformMatrix(candidates);
		matrix = withLeg(matrix, O, EngineFixtures.pointOf(F3_ID), 1);
		matrix = withLeg(matrix, t1().point(), EngineFixtures.pointOf(F2_ID), 2);
		matrix = withLeg(matrix, t1().point(), EngineFixtures.pointOf(F3_ID), 30);

		TimelineDto timeline = plan(candidates, matrix);

		assertThat(refIdsOf(timeline, PlaceCategory.FOOD)).containsExactly(F2_ID);
	}

	@Test
	@DisplayName("AC-S5: 첫 카테고리는 출발지 기준 최근접 → T2(O→T1=20, O→T2=5)")
	void firstCategoryIsMeasuredFromOrigin() {
		List<PlaceCandidateDto> candidates = List.of(t1(0.9), t2(0.8));
		TravelTimeMatrix matrix = uniformMatrix(candidates);
		matrix = withLeg(matrix, O, t1().point(), 20);
		matrix = withLeg(matrix, O, EngineFixtures.pointOf(T2_ID), 5);

		TimelineDto timeline = plan(candidates, matrix);

		assertThat(refIds(timeline)).containsExactly(T2_ID);
	}

	// ---- AC-S6 ----

	@Test
	@DisplayName("AC-S6(i): 이동시간이 같으면 순위가 앞선 F1(0.9) 을 고른다")
	void travelTieGoesToHigherRank() {
		List<PlaceCandidateDto> candidates = List.of(t1(), food(F2_ID, 0.8), food(F1_ID, 0.9));

		TimelineDto timeline = plan(candidates, uniformMatrix(candidates));

		assertThat(refIdsOf(timeline, PlaceCategory.FOOD)).containsExactly(F1_ID);
	}

	@Test
	@DisplayName("AC-S6(ii): 가중 점수·이동시간이 모두 같으면 입력 순서 → [T1, F2, F1] 에서 F2")
	void scoreTieGoesToInputOrderF2First() {
		List<PlaceCandidateDto> candidates = List.of(t1(), food(F2_ID, 0.8), food(F1_ID, 0.8));

		TimelineDto timeline = plan(candidates, uniformMatrix(candidates));

		assertThat(refIdsOf(timeline, PlaceCategory.FOOD)).containsExactly(F2_ID);
	}

	@Test
	@DisplayName("AC-S6(iii): 입력 순서를 [T1, F1, F2] 로 바꾸면 F1")
	void scoreTieGoesToInputOrderF1First() {
		List<PlaceCandidateDto> candidates = List.of(t1(), food(F1_ID, 0.8), food(F2_ID, 0.8));

		TimelineDto timeline = plan(candidates, uniformMatrix(candidates));

		assertThat(refIdsOf(timeline, PlaceCategory.FOOD)).containsExactly(F1_ID);
	}

	// ---- AC-W1 · W2 ----

	private static List<PlaceCandidateDto> w1Candidates() {
		return List.of(t1(), food(F1_ID, 0.5), food(F2_ID, 0.4));
	}

	@Test
	@DisplayName("AC-W1(i): 중립 가중치(FakeRatingWeightProvider) → F1(0.5 > 0.4)")
	void neutralWeightKeepsScoreOrder() {
		List<PlaceCandidateDto> candidates = w1Candidates();

		TimelineDto timeline = plan(candidates, uniformMatrix(candidates));

		assertThat(refIdsOf(timeline, PlaceCategory.FOOD)).containsExactly(F1_ID);
	}

	@Test
	@DisplayName("AC-W1(ii): F2 가중치 1.5 → F2(0.6 > 0.5)")
	void weightChangesOrder() {
		List<PlaceCandidateDto> candidates = w1Candidates();
		RecordingWeights weights = new RecordingWeights(Map.of(F2_ID, 1.5));

		TimelineDto timeline = plan(weights, candidates, uniformMatrix(candidates));

		assertThat(refIdsOf(timeline, PlaceCategory.FOOD)).containsExactly(F2_ID);
	}

	@Test
	@DisplayName("AC-W2: 가중치는 한 번만 곱한다 — F2 가중치 1.2 → 0.48 < 0.5 이므로 F1 (두 번 곱하면 0.576 으로 F2)")
	void weightIsAppliedOnce() {
		List<PlaceCandidateDto> candidates = w1Candidates();
		RecordingWeights weights = new RecordingWeights(Map.of(F2_ID, 1.2));

		TimelineDto timeline = plan(weights, candidates, uniformMatrix(candidates));

		assertThat(refIdsOf(timeline, PlaceCategory.FOOD)).containsExactly(F1_ID);
	}

	// ---- AC-W3 ----

	@Test
	@DisplayName("AC-W3: 후보 N개면 weightOf 를 입력 순서대로 후보당 정확히 1회 호출한다")
	void weightOfCalledOncePerCandidateInInputOrder() {
		RecordingWeights weights = RecordingWeights.neutral();

		engine(weights).plan(b0Input(END), b0Matrix());

		assertThat(weights.calls()).containsExactly("LOCAL_POI:21", "LOCAL_POI:11", "PARK_COURSE:1");
	}

	@Test
	@DisplayName("AC-W3: 마감 교체·제거가 반복되어도 weightOf 호출 수는 후보 수와 같다")
	void weightOfCallCountDoesNotGrowWithDeadlineLoop() {
		RecordingWeights weights = RecordingWeights.neutral();

		engine(weights).plan(b0Input(EngineFixtures.START), b0Matrix());

		assertThat(weights.calls()).hasSize(3);
	}

	@Test
	@DisplayName("AC-W3: 후보 0개면 weightOf 를 호출하지 않는다")
	void weightOfNotCalledWithoutCandidates() {
		RecordingWeights weights = RecordingWeights.neutral();

		engine(weights).plan(input(List.of(), END), TravelTimeMatrix.empty());

		assertThat(weights.calls()).isEmpty();
	}

	// ---- AC-W4 ----

	@Test
	@DisplayName("AC-W4: score 0.0 인 유일한 FOOD 후보도 제외하지 않는다")
	void zeroScoreCandidateIsKept() {
		List<PlaceCandidateDto> candidates = List.of(t1(), food(F1_ID, 0.0));

		TimelineDto timeline = plan(candidates, uniformMatrix(candidates));

		assertThat(refIdsOf(timeline, PlaceCategory.FOOD)).containsExactly(F1_ID);
	}

	@Test
	@DisplayName("AC-W4: 가중치 0.0 인 유일한 FOOD 후보도 제외하지 않는다")
	void zeroWeightCandidateIsKept() {
		List<PlaceCandidateDto> candidates = List.of(t1(), f1());
		RecordingWeights weights = new RecordingWeights(Map.of(F1_ID, 0.0));

		TimelineDto timeline = plan(weights, candidates, uniformMatrix(candidates));

		assertThat(refIdsOf(timeline, PlaceCategory.FOOD)).containsExactly(F1_ID);
	}

	// ---- AC-W5 ----

	private static List<PlaceCandidateDto> w5Candidates() {
		return List.of(t1(), food(F1_ID, 0.5), food(F2_ID, 0.5), food(F3_ID, 0.5));
	}

	private static RecordingWeights w5Weights() {
		return new RecordingWeights(Map.of(F1_ID, -1.0, F2_ID, Double.NaN, F3_ID, 1.0));
	}

	@Test
	@DisplayName("AC-W5: 음수·NaN 가중치는 0.0 으로 정규화되어 예외 없이 F3 을 고른다")
	void invalidWeightsAreSanitized() {
		List<PlaceCandidateDto> candidates = w5Candidates();
		TravelTimeMatrix matrix = uniformMatrix(candidates);

		assertThatCode(() -> plan(w5Weights(), candidates, matrix)).doesNotThrowAnyException();
		assertThat(refIdsOf(plan(w5Weights(), candidates, matrix), PlaceCategory.FOOD)).containsExactly(F3_ID);
	}

	@Test
	@DisplayName("AC-W5: 정규화 후 FOOD 순위는 [F3, F1, F2] — F3 이 마감을 넘기면 다음 순위 F1 로 교체된다(F2 아님)")
	void sanitizedRankOrderDrivesReplacement() {
		List<PlaceCandidateDto> candidates = w5Candidates();
		TravelTimeMatrix matrix = withLeg(uniformMatrix(candidates), EngineFixtures.pointOf(F3_ID), O, 100);

		// [T1, F3]: F3 10:50~11:50, 귀가 13:30 > 12:30 → F1: 귀가 12:00 <= 12:30
		TimelineDto timeline = engine(w5Weights()).plan(input(candidates, at("12:30")), matrix);

		assertThat(refIdsOf(timeline, PlaceCategory.FOOD)).containsExactly(F1_ID);
	}
}
