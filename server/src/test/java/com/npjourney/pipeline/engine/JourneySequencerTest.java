package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.c1;
import static com.npjourney.pipeline.engine.EngineFixtures.food;
import static com.npjourney.pipeline.engine.EngineFixtures.l1;
import static com.npjourney.pipeline.engine.EngineFixtures.s1;
import static com.npjourney.pipeline.engine.EngineFixtures.sightseeing;
import static com.npjourney.pipeline.engine.EngineFixtures.t1;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("JourneySequencer (CATEGORY_ORDER · rank)")
class JourneySequencerTest {

	private final JourneySequencer sequencer = new JourneySequencer();

	private static ScoredCandidate scored(PlaceCandidateDto candidate, double weightedScore) {
		return new ScoredCandidate(candidate, weightedScore);
	}

	// ---- AC-S7 ----

	@Test
	@DisplayName("AC-S7: CATEGORY_ORDER 는 PlaceCategory 의 모든 값을 정확히 한 번씩 담는다")
	void categoryOrderContainsEveryCategoryOnce() {
		assertThat(JourneySequencer.CATEGORY_ORDER)
				.doesNotHaveDuplicates()
				.containsExactlyInAnyOrder(PlaceCategory.values());
	}

	@Test
	@DisplayName("AC-S7: CATEGORY_ORDER 는 TRAIL, FOOD, SIGHTSEEING, EXPERIENCE, COMMERCIAL, LODGING 순서다")
	void categoryOrderIsFixed() {
		assertThat(JourneySequencer.CATEGORY_ORDER).containsExactly(
				PlaceCategory.TRAIL, PlaceCategory.FOOD, PlaceCategory.SIGHTSEEING,
				PlaceCategory.EXPERIENCE, PlaceCategory.COMMERCIAL, PlaceCategory.LODGING);
	}

	// ---- AC-S8 ----

	@Test
	@DisplayName("AC-S8: rank 는 후보가 있는 카테고리만 CATEGORY_ORDER 순서로 담는다")
	void rankKeepsOnlyPresentCategoriesInOrder() {
		List<ScoredCandidate> input = List.of(
				scored(l1(), 0.4), scored(s1(), 0.7), scored(c1(), 0.5), scored(t1(), 0.9));

		List<CategoryRanking> rankings = sequencer.rank(input);

		assertThat(rankings).extracting(CategoryRanking::category).containsExactly(
				PlaceCategory.TRAIL, PlaceCategory.SIGHTSEEING, PlaceCategory.COMMERCIAL, PlaceCategory.LODGING);
	}

	@Test
	@DisplayName("AC-S8: 각 카테고리의 ranked 는 가중 점수 내림차순이다")
	void rankSortsEachCategoryByWeightedScoreDescending() {
		PlaceCandidateDto low = food(12L, 0.1);
		PlaceCandidateDto high = food(13L, 0.1);
		PlaceCandidateDto middle = food(14L, 0.1);
		List<ScoredCandidate> input = List.of(
				scored(low, 0.2), scored(t1(), 0.9), scored(high, 0.9), scored(middle, 0.5));

		List<CategoryRanking> rankings = sequencer.rank(input);

		assertThat(rankings).hasSize(2);
		assertThat(rankings.get(1).category()).isEqualTo(PlaceCategory.FOOD);
		assertThat(rankings.get(1).ranked()).containsExactly(high, middle, low);
	}

	@Test
	@DisplayName("AC-S8: 가중 점수가 같으면 입력 순서를 유지한다(안정 정렬)")
	void rankKeepsInputOrderOnTies() {
		PlaceCandidateDto first = sightseeing(22L, 0.3);
		PlaceCandidateDto second = sightseeing(23L, 0.3);
		PlaceCandidateDto top = sightseeing(24L, 0.3);
		PlaceCandidateDto third = sightseeing(25L, 0.3);
		List<ScoredCandidate> input = List.of(
				scored(first, 0.5), scored(second, 0.5), scored(top, 0.8), scored(third, 0.5));

		List<CategoryRanking> rankings = sequencer.rank(input);

		assertThat(rankings).singleElement().satisfies(ranking ->
				assertThat(ranking.ranked()).containsExactly(top, first, second, third));
	}

	@Test
	@DisplayName("AC-S8: 입력이 빈 목록이면 빈 목록이다")
	void rankOfEmptyInputIsEmpty() {
		assertThat(sequencer.rank(List.of())).isEmpty();
	}

	// ---- AC-W5 (rank 부분) ----

	@Test
	@DisplayName("AC-W5: 정규화된 0.0 동점(F1, F2)은 입력 순서로 F3 뒤에 온다 → FOOD [F3, F1, F2]")
	void rankPutsSanitizedZerosAfterPositiveInInputOrder() {
		PlaceCandidateDto f1 = food(11L, 0.5);
		PlaceCandidateDto f2 = food(12L, 0.5);
		PlaceCandidateDto f3 = food(13L, 0.5);
		List<ScoredCandidate> input = List.of(
				scored(t1(), 0.9), scored(f1, 0.0), scored(f2, 0.0), scored(f3, 0.5));

		List<CategoryRanking> rankings = sequencer.rank(input);

		assertThat(rankings).extracting(CategoryRanking::category)
				.containsExactly(PlaceCategory.TRAIL, PlaceCategory.FOOD);
		assertThat(rankings.get(1).ranked()).containsExactly(f3, f1, f2);
	}
}
