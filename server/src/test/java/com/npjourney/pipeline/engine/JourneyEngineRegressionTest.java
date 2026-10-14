package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.B0_SCHEDULE;
import static com.npjourney.pipeline.engine.EngineFixtures.END;
import static com.npjourney.pipeline.engine.EngineFixtures.O;
import static com.npjourney.pipeline.engine.EngineFixtures.START;
import static com.npjourney.pipeline.engine.EngineFixtures.at;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Candidates;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Matrix;
import static com.npjourney.pipeline.engine.EngineFixtures.categories;
import static com.npjourney.pipeline.engine.EngineFixtures.inputWith;
import static com.npjourney.pipeline.engine.EngineFixtures.schedule;
import static com.npjourney.pipeline.engine.EngineFixtures.stays;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.fake.FakeCandidateSearch;
import com.npjourney.pipeline.fake.FakeRatingWeightProvider;
import com.npjourney.pipeline.fake.FakeTravelTimeService;
import com.npjourney.pipeline.support.SessionConditionFixtures;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

@DisplayName("JourneyEngine engine-1 회귀 — 새 규칙이 걸리지 않는 입력의 불변 (AC-RG2, AC-RG3)")
class JourneyEngineRegressionTest {

	static Stream<Arguments> staminaAndRestGrid() {
		List<StaminaLevel> levels = Arrays.asList(null, StaminaLevel.LIGHT, StaminaLevel.NORMAL, StaminaLevel.ACTIVE);
		List<Integer> rests = Arrays.asList(null, 0);
		return levels.stream().flatMap(level -> rests.stream().map(rest -> Arguments.of(level, rest)));
	}

	@ParameterizedTest(name = "AC-RG2: B0 END 18:00, staminaLevel={0}, restMin={1} → engine-1 AC-T1 표와 equals")
	@MethodSource("staminaAndRestGrid")
	void acRg2_b0IsUnchangedAcrossStaminaAndZeroRest(StaminaLevel level, Integer restMin) {
		TimelineDto timeline = EngineFixtures.engine().plan(
				inputWith(b0Candidates(), END, level, restMin), b0Matrix());

		assertThat(schedule(timeline)).isEqualTo(B0_SCHEDULE);
		assertThat(timeline.departure()).isEqualTo(START);
		assertThat(timeline.originTravelMin()).isEqualTo(10);
		assertThat(timeline.returnTravelMin()).isEqualTo(10);
		assertThat(timeline.returnArrival()).isEqualTo(at("13:10"));
	}

	@Test
	@DisplayName("AC-RG2: 8조합의 결과는 서로 equals")
	void acRg2_allGridResultsAreEqual() {
		TimelineDto baseline = EngineFixtures.engine().plan(inputWith(b0Candidates(), END, null, null), b0Matrix());

		assertThat(staminaAndRestGrid().count()).isEqualTo(8);
		staminaAndRestGrid().forEach(arguments -> {
			Object[] values = arguments.get();
			TimelineDto timeline = EngineFixtures.engine().plan(
					inputWith(b0Candidates(), END, (StaminaLevel) values[0], (Integer) values[1]), b0Matrix());
			assertThat(timeline).isEqualTo(baseline);
		});
	}

	// ---- AC-RG3 ----

	private static TimelineDto planWithFakes(StaminaLevel level) {
		List<PlaceCandidateDto> candidates = new FakeCandidateSearch()
				.search(SessionConditionFixtures.withRegion(ParkName.NAEJANGSAN))
				.candidates();
		TravelTimeMatrix matrix = new FakeTravelTimeService().buildMatrix(O, candidates, TransportType.PRIVATE_CAR);
		JourneyEngine engine = new JourneyEngine(
				new FakeRatingWeightProvider(), new StayTimePolicy(StayTimeProperties.defaults()));
		return engine.plan(inputWith(candidates, START, at("20:00"), level, null), matrix);
	}

	@ParameterizedTest(name = "AC-RG3: Fake NAEJANGSAN, staminaLevel={0} → TRAIL·FOOD·SIGHTSEEING, stayMin 90·60·40")
	@MethodSource("fakeStaminaLevels")
	void acRg3_fakeFixtureKeepsShapeForEveryStamina(StaminaLevel level) {
		TimelineDto timeline = planWithFakes(level);

		assertThat(categories(timeline)).containsExactly(
				PlaceCategory.TRAIL, PlaceCategory.FOOD, PlaceCategory.SIGHTSEEING);
		assertThat(stays(timeline)).containsExactly(90, 60, 40);
	}

	static Stream<Arguments> fakeStaminaLevels() {
		return Stream.of(
				Arguments.of((StaminaLevel) null),
				Arguments.of(StaminaLevel.LIGHT),
				Arguments.of(StaminaLevel.ACTIVE));
	}

	@Test
	@DisplayName("AC-RG3: null·LIGHT·ACTIVE 세 결과는 서로 equals")
	void acRg3_fakeFixtureResultsAreEqual() {
		TimelineDto none = planWithFakes(null);

		assertThat(none.slots()).hasSize(3);
		assertThat(planWithFakes(StaminaLevel.LIGHT)).isEqualTo(none);
		assertThat(planWithFakes(StaminaLevel.ACTIVE)).isEqualTo(none);
	}
}
