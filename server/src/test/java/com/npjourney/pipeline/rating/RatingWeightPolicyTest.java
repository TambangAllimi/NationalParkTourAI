package com.npjourney.pipeline.rating;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 평점 → 가중치 공식(AC-RW-P1~P4). 순수 JUnit. */
@DisplayName("RatingWeightPolicy 보정 평균 공식")
class RatingWeightPolicyTest {

	private static final double TOLERANCE = 1e-3;
	private static final double LOWER_BOUND = 1.0 / 3.0;
	private static final double UPPER_BOUND = 5.0 / 3.0;

	@Test
	@DisplayName("AC-RW-P1 이력이 없으면(count 0) 1.0 이다")
	void noHistoryIsNeutral() {
		assertThat(RatingWeightPolicy.weightOf(0, 0)).isEqualTo(RatingWeightPolicy.NEUTRAL_WEIGHT).isEqualTo(1.0);
	}

	@ParameterizedTest(name = "AC-RW-P2 {0}점 × {1}건 → {2}")
	@CsvSource({ "1, 1, 0.833", "1, 10, 0.487", "2, 5, 0.792", "4, 5, 1.208", "5, 10, 1.513" })
	@DisplayName("AC-RW-P2 명세의 예 5개와 일치한다")
	void matchesSpecExamples(long rating, long count, double expected) {
		assertThat(RatingWeightPolicy.weightOf(rating * count, count)).isCloseTo(expected, within(TOLERANCE));
	}

	@ParameterizedTest(name = "AC-RW-P3 3점 × {0}건 → 1.0")
	@ValueSource(longs = { 1, 2, 5, 100, 1_000_000 })
	@DisplayName("AC-RW-P3 평점 3점만 있으면 항상 1.0 이다")
	void neutralRatingsStayNeutral(long count) {
		assertThat(RatingWeightPolicy.weightOf(3 * count, count)).isCloseTo(1.0, within(1e-12));
	}

	@ParameterizedTest(name = "AC-RW-P4 {0}점 × {1}건 은 (1/3, 5/3) 안")
	@CsvSource({ "1, 1", "1, 1000000", "5, 1", "5, 1000000", "2, 7", "4, 7" })
	@DisplayName("AC-RW-P4 가중치는 항상 (1/3, 5/3) 범위 안이다")
	void staysWithinOpenBounds(long rating, long count) {
		assertThat(RatingWeightPolicy.weightOf(rating * count, count)).isGreaterThan(LOWER_BOUND)
				.isLessThan(UPPER_BOUND);
	}

	@Test
	@DisplayName("AC-RW-P4 같은 입력은 같은 출력이다(결정론)")
	void deterministic() {
		assertThat(RatingWeightPolicy.weightOf(17, 5)).isEqualTo(RatingWeightPolicy.weightOf(17, 5));
	}
}
