package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.at;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.pipeline.engine.EngineRuleProperties.MealWindow;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

@DisplayName("MealPlanner.isApplicable 적용 대상 판정 (AC-ME11)")
class MealPlannerTest {

	private static final MealWindow LUNCH = new MealWindow(LocalTime.of(11, 30), LocalTime.of(13, 30));
	private static final int MINIMUM_FOOD_STAY_MIN = 30;

	static Stream<Arguments> windowOverlaps() {
		return Stream.of(
				Arguments.of("09:00", "11:00", false),
				Arguments.of("09:00", "11:59", false),
				Arguments.of("09:00", "12:00", true),
				Arguments.of("13:00", "18:00", true),
				Arguments.of("13:01", "18:00", false),
				Arguments.of("09:00", "18:00", true));
	}

	@ParameterizedTest(name = "AC-ME11: 일정 [{0}, {1}] 와 창 [11:30,13:30) 겹침이 최소 30분이면 적용 대상 = {2}")
	@MethodSource("windowOverlaps")
	void acMe11_applicableOnlyWhenOverlapReachesMinimumFoodStay(String start, String end, boolean expected) {
		assertThat(MealPlanner.isApplicable(LUNCH, at(start), at(end), MINIMUM_FOOD_STAY_MIN)).isEqualTo(expected);
	}

	@Test
	@DisplayName("AC-ME11: 끝 시각의 오프셋이 달라도(09:00Z = 18:00+09:00) 순간으로 비교해 겹침 30분이면 true")
	void acMe11_endTimeWithDifferentOffsetIsComparedAsInstant() {
		OffsetDateTime start = at("13:00");
		OffsetDateTime endInUtc = OffsetDateTime.parse("2026-10-10T09:00:00Z");

		assertThat(MealPlanner.isApplicable(LUNCH, start, endInUtc, MINIMUM_FOOD_STAY_MIN)).isTrue();
	}
}
