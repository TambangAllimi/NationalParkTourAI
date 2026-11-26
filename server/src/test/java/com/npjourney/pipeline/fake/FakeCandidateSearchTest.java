package com.npjourney.pipeline.fake;

import static com.npjourney.pipeline.contract.PortContractAssertions.assertScoreDescendingWithinCategory;
import static com.npjourney.pipeline.contract.PortContractAssertions.assertStageConsistent;
import static com.npjourney.pipeline.support.SessionConditionFixtures.withRegion;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;

import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.RelaxationStage;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

@DisplayName("FakeCandidateSearch")
class FakeCandidateSearchTest {

	private static final double REGION_TOLERANCE_DEGREES = 0.1;

	private final FakeCandidateSearch search = new FakeCandidateSearch();

	@ParameterizedTest(name = "AC-E1: {0} 후보는 3곳이다")
	@EnumSource(ParkName.class)
	void returnsThreeCandidates(ParkName region) {
		CandidateSetDto result = search.search(withRegion(region));

		assertThat(result.candidates()).hasSize(3);
	}

	@ParameterizedTest(name = "AC-E1: {0} 후보는 TRAIL → FOOD → SIGHTSEEING 순서로 카테고리가 하나씩이다")
	@EnumSource(ParkName.class)
	void returnsOneCandidatePerCategoryInOrder(ParkName region) {
		CandidateSetDto result = search.search(withRegion(region));

		assertThat(result.candidates()).extracting(PlaceCandidateDto::category)
				.containsExactly(PlaceCategory.TRAIL, PlaceCategory.FOOD, PlaceCategory.SIGHTSEEING);
	}

	@ParameterizedTest(name = "AC-E1: {0} 후보의 placeRefId 는 900000 이상이다")
	@EnumSource(ParkName.class)
	void placeRefIdsAreAtLeast900000(ParkName region) {
		CandidateSetDto result = search.search(withRegion(region));

		assertThat(result.candidates()).extracting(PlaceCandidateDto::placeRefId)
				.isNotEmpty()
				.allSatisfy(id -> assertThat(id).isGreaterThanOrEqualTo(900_000L));
	}

	@ParameterizedTest(name = "AC-E1: {0} 후보 이름은 (샘플) 로 끝난다")
	@EnumSource(ParkName.class)
	void namesEndWithSampleMarker(ParkName region) {
		CandidateSetDto result = search.search(withRegion(region));

		assertThat(result.candidates()).extracting(PlaceCandidateDto::name)
				.isNotEmpty()
				.allSatisfy(name -> assertThat(name).endsWith("(샘플)"));
	}

	@ParameterizedTest(name = "AC-E1: {0} 는 stage=ALL_CONDITIONS 이고 fallbackThemeIds 가 비어 있다")
	@EnumSource(ParkName.class)
	void stageIsAllConditionsWithoutFallbackThemes(ParkName region) {
		CandidateSetDto result = search.search(withRegion(region));

		assertThat(result.stage()).isEqualTo(RelaxationStage.ALL_CONDITIONS);
		assertThat(result.fallbackThemeIds()).isEmpty();
	}

	@Test
	@DisplayName("AC-E1: 두 권역 6곳의 (placeType, placeRefId) 에 중복이 없다")
	void sixCandidatesAcrossRegionsAreUnique() {
		List<String> keys = candidatesOfBothRegions().stream()
				.map(c -> c.placeType() + ":" + c.placeRefId())
				.toList();

		assertThat(keys).hasSize(6).doesNotHaveDuplicates();
	}

	@Test
	@DisplayName("AC-E1: 두 권역 6곳의 좌표는 모두 다르다 (2.5 제약)")
	void sixCandidatesHaveDistinctPoints() {
		assertThat(candidatesOfBothRegions()).extracting(PlaceCandidateDto::point)
				.hasSize(6)
				.doesNotHaveDuplicates();
	}

	@ParameterizedTest(name = "AC-E1: {0} 후보 좌표는 권역 인근(±0.1°)이다")
	@CsvSource({
			"NAEJANGSAN, 35.49, 126.89",
			"DEOGYUSAN, 35.86, 127.74"
	})
	void pointsAreNearRegionCenter(ParkName region, double centerLat, double centerLng) {
		CandidateSetDto result = search.search(withRegion(region));

		assertThat(result.candidates()).isNotEmpty().allSatisfy(candidate -> {
			assertThat(candidate.point().lat()).isCloseTo(centerLat, within(REGION_TOLERANCE_DEGREES));
			assertThat(candidate.point().lng()).isCloseTo(centerLng, within(REGION_TOLERANCE_DEGREES));
		});
	}

	@ParameterizedTest(name = "AC-E2: {0} 결과는 카테고리 안에서 score 내림차순이다")
	@EnumSource(ParkName.class)
	void scoresAreDescendingWithinCategory(ParkName region) {
		CandidateSetDto result = search.search(withRegion(region));

		assertScoreDescendingWithinCategory(result);
	}

	@ParameterizedTest(name = "AC-E2: {0} 결과는 단계·중복 계약(assertStageConsistent)을 지킨다")
	@EnumSource(ParkName.class)
	void resultIsStageConsistent(ParkName region) {
		CandidateSetDto result = search.search(withRegion(region));

		assertStageConsistent(result);
	}

	@ParameterizedTest(name = "AC-E3: {0} 같은 SessionCondition 으로 두 번 호출하면 equals 다")
	@EnumSource(ParkName.class)
	void sameConditionTwiceIsEqual(ParkName region) {
		var condition = withRegion(region);

		assertThat(search.search(condition)).isEqualTo(search.search(condition));
	}

	@ParameterizedTest(name = "AC-E3: {0} 다른 인스턴스·같은 region 이어도 equals 다")
	@EnumSource(ParkName.class)
	void differentInstanceSameRegionIsEqual(ParkName region) {
		assertThat(search.search(withRegion(region))).isEqualTo(search.search(withRegion(region)));
	}

	@Test
	@DisplayName("AC-E4: region 이 null 이면 candidates 가 빈 목록이다")
	void nullRegionReturnsNoCandidates() {
		CandidateSetDto result = search.search(withRegion(null));

		assertThat(result.candidates()).isEmpty();
	}

	@Test
	@DisplayName("AC-E4: region 이 null 이면 stage=THEME_FALLBACK, fallbackThemeIds 는 빈 목록이다")
	void nullRegionFallsBackToThemeStage() {
		CandidateSetDto result = search.search(withRegion(null));

		assertThat(result.stage()).isEqualTo(RelaxationStage.THEME_FALLBACK);
		assertThat(result.fallbackThemeIds()).isEmpty();
	}

	@Test
	@DisplayName("AC-E4: region 이 null 인 결과도 단계 계약(assertStageConsistent)을 지킨다")
	void nullRegionResultIsStageConsistent() {
		assertStageConsistent(search.search(withRegion(null)));
	}

	@Test
	@DisplayName("AC-E5: condition 이 null 이면 NullPointerException")
	void nullConditionIsRejected() {
		assertThatThrownBy(() -> search.search(null)).isInstanceOf(NullPointerException.class);
	}

	private List<PlaceCandidateDto> candidatesOfBothRegions() {
		return Stream.of(ParkName.values())
				.flatMap(region -> search.search(withRegion(region)).candidates().stream())
				.toList();
	}
}
