package com.npjourney.pipeline.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.DataSource;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** 점수 공식·상수(AC-G1~G4). Spring 없음. */
@DisplayName("CandidateScorer 점수 공식")
class CandidateScorerTest {

	private static final double TOLERANCE = 1e-9;
	private static final GeoPointDto ANCHOR = new GeoPointDto(35.0, 127.0);

	@Test
	@DisplayName("AC-G1 코스 점수는 출처별 3.0 / 2.0 / 1.0 이다")
	void courseScoreBySource() {
		assertThat(CandidateScorer.courseScore(DataSource.PLAN_A_OFFICIAL)).isEqualTo(3.0);
		assertThat(CandidateScorer.courseScore(DataSource.PLAN_B_PUBLIC)).isEqualTo(2.0);
		assertThat(CandidateScorer.courseScore(DataSource.PLAN_B_TEAM)).isEqualTo(1.0);
	}

	@Test
	@DisplayName("AC-G2 F05 불변식: 거리·태그 가산 최댓값이 출처 한 단계보다 작다(상수)")
	void nonSourceBonusIsBelowSourceStep() {
		double maxBonus = CandidateScorer.DISTANCE_WEIGHT
				+ CandidateScorer.TAG_MATCH_BONUS * CandidateScorer.MAX_TAG_MATCHES;

		assertThat(maxBonus).isLessThan(CandidateScorer.SOURCE_STEP);
	}

	@Test
	@DisplayName("AC-G2 F05 불변식: 최악의 공공 POI 가 최고의 팀조사 POI 보다 점수가 높다")
	void worstPublicBeatsBestTeam() {
		double worstPublic = CandidateScorer.poiScore(DataSource.PLAN_B_PUBLIC, 0.0, 0);
		double bestTeam = CandidateScorer.poiScore(DataSource.PLAN_B_TEAM, 1.0, CandidateScorer.MAX_TAG_MATCHES + 5);

		assertThat(worstPublic).isGreaterThan(bestTeam);
	}

	static Stream<Arguments> proximityCases() {
		return Stream.of(
				Arguments.of("중심", 0.0, 0.0, 1.0),
				Arguments.of("위도 +0.045(가장자리)", 0.045, 0.0, 0.0),
				Arguments.of("경도 -0.0225", 0.0, -0.0225, 0.5),
				Arguments.of("(+0.009, +0.018) 최댓값 기준", 0.009, 0.018, 0.6),
				Arguments.of("상자 밖 +0.09 는 음수가 아니라 0", 0.09, 0.0, 0.0));
	}

	@ParameterizedTest(name = "AC-G3 {0} → {3}")
	@MethodSource("proximityCases")
	@DisplayName("AC-G3 근접도는 체비셰프 거리/반경으로 0~1 이다")
	void proximity(String label, double dLat, double dLng, double expected) {
		GeoPointDto point = new GeoPointDto(ANCHOR.lat() + dLat, ANCHOR.lng() + dLng);

		assertThat(CandidateScorer.proximity(ANCHOR, point)).isCloseTo(expected, within(TOLERANCE));
	}

	@Test
	@DisplayName("AC-G4 취향 3개가 모두 일치해도 가산은 MAX_TAG_MATCHES(2)개까지다")
	void tagBonusIsCapped() {
		int threeMatches = CandidateScorer.matchedTagCount(Set.of("한식", "카페", "가족식당"), "한식, 카페, 가족식당");

		assertThat(threeMatches).isEqualTo(3);
		assertThat(CandidateScorer.poiScore(DataSource.PLAN_B_PUBLIC, 0.5, threeMatches))
				.isEqualTo(CandidateScorer.poiScore(DataSource.PLAN_B_PUBLIC, 0.5, CandidateScorer.MAX_TAG_MATCHES));
	}

	@Test
	@DisplayName("AC-G4 POI 점수 = 출처 + 0.5×근접도 + 0.2×min(일치,2)")
	void poiScoreFormula() {
		assertThat(CandidateScorer.poiScore(DataSource.PLAN_B_PUBLIC, 0.5, 1)).isCloseTo(2.45, within(TOLERANCE));
		assertThat(CandidateScorer.poiScore(DataSource.PLAN_A_OFFICIAL, 1.0, 2)).isCloseTo(3.9, within(TOLERANCE));
		assertThat(CandidateScorer.poiScore(DataSource.PLAN_B_TEAM, 0.0, 0)).isCloseTo(1.0, within(TOLERANCE));
	}
}
