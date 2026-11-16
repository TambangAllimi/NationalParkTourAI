package com.npjourney.pipeline.contract;

import static com.npjourney.pipeline.contract.PortContractAssertions.assertMatrixComplete;
import static com.npjourney.pipeline.contract.PortContractAssertions.assertReasonsMatchSlots;
import static com.npjourney.pipeline.contract.PortContractAssertions.assertScoreDescendingWithinCategory;
import static com.npjourney.pipeline.contract.PortContractAssertions.assertStageConsistent;
import static com.npjourney.pipeline.contract.PortContractAssertions.assertWeightNonNegative;
import static com.npjourney.pipeline.support.DtoFixtures.ORIGIN;
import static com.npjourney.pipeline.support.DtoFixtures.candidate;
import static com.npjourney.pipeline.support.DtoFixtures.slot;
import static com.npjourney.pipeline.support.DtoFixtures.timeline;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.RelaxationStage;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.ReasonResultDto;
import com.npjourney.pipeline.dto.RouteResultDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.dto.TravelTimeMatrix.Leg;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 공용 계약 검증 도우미가 위반을 실제로 잡아내는지 확인한다.
 * ③④가 같은 도우미로 자기 구현을 검증하므로, 항상 통과하는 도우미가 되지 않도록 보호한다.
 */
@DisplayName("PortContractAssertions: 위반을 잡아낸다")
class PortContractAssertionsTest {

	private static CandidateSetDto setOf(List<PlaceCandidateDto> candidates, RelaxationStage stage, List<Long> themeIds) {
		return new CandidateSetDto(candidates, stage, themeIds);
	}

	@Test
	@DisplayName("score 내림차순이면 통과한다 (같은 점수 포함)")
	void descendingScoresPass() {
		CandidateSetDto set = setOf(List.of(
				candidate(1, PlaceCategory.FOOD, 0.9),
				candidate(2, PlaceCategory.FOOD, 0.9),
				candidate(3, PlaceCategory.FOOD, 0.1)), RelaxationStage.ALL_CONDITIONS, List.of());

		assertThatCode(() -> assertScoreDescendingWithinCategory(set)).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("같은 카테고리에서 score 가 오름차순이면 실패한다")
	void ascendingScoresWithinCategoryFail() {
		CandidateSetDto set = setOf(List.of(
				candidate(1, PlaceCategory.FOOD, 0.1),
				candidate(2, PlaceCategory.FOOD, 0.9)), RelaxationStage.ALL_CONDITIONS, List.of());

		assertThatThrownBy(() -> assertScoreDescendingWithinCategory(set)).isInstanceOf(AssertionError.class);
	}

	@Test
	@DisplayName("카테고리가 다르면 score 순서가 달라도 통과한다")
	void ascendingScoresAcrossCategoriesPass() {
		CandidateSetDto set = setOf(List.of(
				candidate(1, PlaceCategory.FOOD, 0.1),
				candidate(2, PlaceCategory.TRAIL, 0.9)), RelaxationStage.ALL_CONDITIONS, List.of());

		assertThatCode(() -> assertScoreDescendingWithinCategory(set)).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("THEME_FALLBACK 이고 후보가 없으면 단계 계약을 지킨다")
	void themeFallbackWithoutCandidatesPasses() {
		CandidateSetDto set = setOf(List.of(), RelaxationStage.THEME_FALLBACK, List.of(1L));

		assertThatCode(() -> assertStageConsistent(set)).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("THEME_FALLBACK 인데 후보가 있으면 실패한다")
	void themeFallbackWithCandidatesFails() {
		CandidateSetDto set = setOf(List.of(candidate(1)), RelaxationStage.THEME_FALLBACK, List.of());

		assertThatThrownBy(() -> assertStageConsistent(set)).isInstanceOf(AssertionError.class);
	}

	@Test
	@DisplayName("폴백이 아닌데 후보가 없으면 실패한다")
	void nonFallbackWithoutCandidatesFails() {
		CandidateSetDto set = setOf(List.of(), RelaxationStage.ALL_CONDITIONS, List.of());

		assertThatThrownBy(() -> assertStageConsistent(set)).isInstanceOf(AssertionError.class);
	}

	@Test
	@DisplayName("폴백이 아닌데 fallbackThemeIds 가 있으면 실패한다")
	void nonFallbackWithThemeIdsFails() {
		CandidateSetDto set = setOf(List.of(candidate(1)), RelaxationStage.WITHOUT_WALK_LEVEL, List.of(7L));

		assertThatThrownBy(() -> assertStageConsistent(set)).isInstanceOf(AssertionError.class);
	}

	@Test
	@DisplayName("(placeType, placeRefId) 가 중복이면 실패한다")
	void duplicateCandidateKeysFail() {
		CandidateSetDto set = setOf(List.of(candidate(1), candidate(1)), RelaxationStage.ALL_CONDITIONS, List.of());

		assertThatThrownBy(() -> assertStageConsistent(set)).isInstanceOf(AssertionError.class);
	}

	@Test
	@DisplayName("모든 구간이 있는 행렬은 완전성 검증을 통과한다")
	void completeMatrixPasses() {
		PlaceCandidateDto only = candidate(1);
		RouteResultDto route = new RouteResultDto(5, 1000, true);
		TravelTimeMatrix matrix = new TravelTimeMatrix(Map.of(
				new Leg(ORIGIN, only.point()), route,
				new Leg(only.point(), ORIGIN), route));

		assertThatCode(() -> assertMatrixComplete(ORIGIN, List.of(only), matrix)).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("귀가 구간(c→origin)이 없으면 완전성 검증이 실패한다")
	void matrixMissingReturnLegFails() {
		PlaceCandidateDto only = candidate(1);
		TravelTimeMatrix matrix = new TravelTimeMatrix(Map.of(
				new Leg(ORIGIN, only.point()), new RouteResultDto(5, 1000, true)));

		assertThatThrownBy(() -> assertMatrixComplete(ORIGIN, List.of(only), matrix))
				.isInstanceOf(AssertionError.class);
	}

	@Test
	@DisplayName("구간 시간이 음수이면 완전성 검증이 실패한다")
	void matrixWithNegativeDurationFails() {
		PlaceCandidateDto only = candidate(1);
		RouteResultDto negative = new RouteResultDto(-1, 1000, true);
		TravelTimeMatrix matrix = new TravelTimeMatrix(Map.of(
				new Leg(ORIGIN, only.point()), negative,
				new Leg(only.point(), ORIGIN), negative));

		assertThatThrownBy(() -> assertMatrixComplete(ORIGIN, List.of(only), matrix))
				.isInstanceOf(AssertionError.class);
	}

	@Test
	@DisplayName("결과 seqNo 가 슬롯 seqNo 의 부분집합이면 통과한다 (일부 슬롯 누락 허용)")
	void subsetOfSlotSeqNosPasses() {
		var timeline = timeline(List.of(slot(1), slot(2), slot(3)));

		assertThatCode(() -> assertReasonsMatchSlots(timeline, List.of(new ReasonResultDto(2, "이유"))))
				.doesNotThrowAnyException();
	}

	@Test
	@DisplayName("슬롯에 없는 seqNo 가 있으면 실패한다")
	void unknownSeqNoFails() {
		var timeline = timeline(List.of(slot(1)));

		assertThatThrownBy(() -> assertReasonsMatchSlots(timeline, List.of(new ReasonResultDto(9, "이유"))))
				.isInstanceOf(AssertionError.class);
	}

	@Test
	@DisplayName("결과 seqNo 가 중복이면 실패한다")
	void duplicateSeqNoFails() {
		var timeline = timeline(List.of(slot(1)));

		assertThatThrownBy(() -> assertReasonsMatchSlots(timeline,
				List.of(new ReasonResultDto(1, "이유1"), new ReasonResultDto(1, "이유2"))))
				.isInstanceOf(AssertionError.class);
	}

	@Test
	@DisplayName("가중치 0.0 과 1.0 은 통과한다")
	void nonNegativeWeightsPass() {
		assertThatCode(() -> {
			assertWeightNonNegative(0.0);
			assertWeightNonNegative(1.0);
		}).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("음수 가중치는 실패한다")
	void negativeWeightFails() {
		assertThatThrownBy(() -> assertWeightNonNegative(-0.1)).isInstanceOf(AssertionError.class);
	}

	@Test
	@DisplayName("NaN 가중치는 실패한다")
	void nanWeightFails() {
		assertThatThrownBy(() -> assertWeightNonNegative(Double.NaN)).isInstanceOf(AssertionError.class);
	}
}
