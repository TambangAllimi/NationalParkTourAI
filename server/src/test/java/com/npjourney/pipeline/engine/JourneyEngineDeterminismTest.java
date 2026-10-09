package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.END;
import static com.npjourney.pipeline.engine.EngineFixtures.END_LATE;
import static com.npjourney.pipeline.engine.EngineFixtures.F2_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.O;
import static com.npjourney.pipeline.engine.EngineFixtures.S2_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.START;
import static com.npjourney.pipeline.engine.EngineFixtures.at;
import static com.npjourney.pipeline.engine.EngineFixtures.c1;
import static com.npjourney.pipeline.engine.EngineFixtures.categories;
import static com.npjourney.pipeline.engine.EngineFixtures.e1;
import static com.npjourney.pipeline.engine.EngineFixtures.engine;
import static com.npjourney.pipeline.engine.EngineFixtures.f1;
import static com.npjourney.pipeline.engine.EngineFixtures.food;
import static com.npjourney.pipeline.engine.EngineFixtures.input;
import static com.npjourney.pipeline.engine.EngineFixtures.l1;
import static com.npjourney.pipeline.engine.EngineFixtures.pointOf;
import static com.npjourney.pipeline.engine.EngineFixtures.poi;
import static com.npjourney.pipeline.engine.EngineFixtures.s1;
import static com.npjourney.pipeline.engine.EngineFixtures.sightseeing;
import static com.npjourney.pipeline.engine.EngineFixtures.t1;
import static com.npjourney.pipeline.engine.EngineFixtures.uniformMatrix;
import static com.npjourney.pipeline.engine.EngineFixtures.withLeg;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.TransportType;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.fake.FakeCandidateSearch;
import com.npjourney.pipeline.fake.FakeRatingWeightProvider;
import com.npjourney.pipeline.fake.FakeTravelTimeService;
import com.npjourney.pipeline.support.SessionConditionFixtures;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

@DisplayName("JourneyEngine 결정론 (AC-R1~R3)")
class JourneyEngineDeterminismTest {

	/** 호출마다 새 인스턴스로 같은 값의 입력·행렬을 만든다. */
	record Scenario(PlanInputDto input, TravelTimeMatrix matrix) {
	}

	private static Scenario s1Given() {
		List<PlaceCandidateDto> candidates = List.of(l1(), c1(), e1(), s1(), f1(), t1());
		return new Scenario(input(candidates, END_LATE), uniformMatrix(candidates));
	}

	private static Scenario d2Given() {
		List<PlaceCandidateDto> candidates = List.of(s1(), f1(), t1(), sightseeing(S2_ID, 0.6));
		TravelTimeMatrix matrix = withLeg(uniformMatrix(candidates), pointOf(S2_ID), O, 2);
		return new Scenario(input(candidates, at("13:05")), matrix);
	}

	private static Scenario d5Given() {
		List<PlaceCandidateDto> candidates = List.of(s1(), f1(), t1(), poi(F2_ID, PlaceCategory.FOOD, 0.5, 30));
		return new Scenario(input(candidates, at("11:30")), uniformMatrix(candidates));
	}

	static Stream<Arguments> scenarios() {
		return Stream.of(
				Arguments.of("AC-S1", (Supplier<Scenario>) JourneyEngineDeterminismTest::s1Given),
				Arguments.of("AC-D2", (Supplier<Scenario>) JourneyEngineDeterminismTest::d2Given),
				Arguments.of("AC-D5", (Supplier<Scenario>) JourneyEngineDeterminismTest::d5Given));
	}

	// ---- AC-R1 ----

	@ParameterizedTest(name = "AC-R1: {0} Given — 같은 입력·행렬로 두 번 plan 하면 equals")
	@MethodSource("scenarios")
	void samePlanTwiceIsEqual(String name, Supplier<Scenario> given) {
		Scenario scenario = given.get();
		JourneyEngine engine = engine();

		TimelineDto first = engine.plan(scenario.input(), scenario.matrix());
		TimelineDto second = engine.plan(scenario.input(), scenario.matrix());

		assertThat(first.slots()).isNotEmpty();
		assertThat(second).isEqualTo(first);
	}

	@ParameterizedTest(name = "AC-R1: {0} Given — 새로 만든 같은 값의 입력·행렬과 새 엔진 인스턴스로도 equals")
	@MethodSource("scenarios")
	void freshInstancesGiveEqualPlan(String name, Supplier<Scenario> given) {
		Scenario first = given.get();
		Scenario second = given.get();

		TimelineDto firstPlan = engine().plan(first.input(), first.matrix());
		TimelineDto secondPlan = engine().plan(second.input(), second.matrix());

		assertThat(firstPlan.slots()).isNotEmpty();
		assertThat(secondPlan).isEqualTo(firstPlan);
	}

	// ---- AC-R2 ----

	private static TimelineDto planWithFakes() {
		List<PlaceCandidateDto> candidates = new FakeCandidateSearch()
				.search(SessionConditionFixtures.withRegion(ParkName.NAEJANGSAN))
				.candidates();
		TravelTimeMatrix matrix = new FakeTravelTimeService().buildMatrix(O, candidates, TransportType.PRIVATE_CAR);
		JourneyEngine engine = new JourneyEngine(
				new FakeRatingWeightProvider(), new StayTimePolicy(StayTimeProperties.defaults()));
		return engine.plan(input(candidates, START, at("20:00")), matrix);
	}

	@Test
	@DisplayName("AC-R2: Fake 픽스처(NAEJANGSAN) → TRAIL·FOOD·SIGHTSEEING, stayMin 90·60·40")
	void fakeFixturePlanHasExpectedShape() {
		TimelineDto timeline = planWithFakes();

		assertThat(categories(timeline)).containsExactly(
				PlaceCategory.TRAIL, PlaceCategory.FOOD, PlaceCategory.SIGHTSEEING);
		assertThat(timeline.slots()).extracting(TimelineSlotDto::stayMin).containsExactly(90, 60, 40);
	}

	@Test
	@DisplayName("AC-R2: Fake 행렬은 모두 근사치 → originTravelEstimated, 앞 두 슬롯 travelEstimated, returnTravelEstimated 가 true")
	void fakeFixturePlanIsAllEstimated() {
		TimelineDto timeline = planWithFakes();

		assertThat(timeline.originTravelEstimated()).isTrue();
		assertThat(timeline.slots()).hasSize(3);
		assertThat(timeline.slots().subList(0, 2)).extracting(TimelineSlotDto::travelEstimated)
				.containsExactly(true, true);
		assertThat(timeline.returnTravelEstimated()).isTrue();
	}

	@Test
	@DisplayName("AC-R2: Fake 픽스처로 두 번 계산하면 equals")
	void fakeFixturePlanIsDeterministic() {
		TimelineDto first = planWithFakes();

		assertThat(first.slots()).isNotEmpty();
		assertThat(planWithFakes()).isEqualTo(first);
	}

	// ---- AC-R3 ----

	@Test
	@DisplayName("AC-R3: 카테고리 간 입력 순서만 다른 두 순열(카테고리 안 상대 순서 유지)의 결과는 equals")
	void crossCategoryInputOrderDoesNotMatter() {
		List<PlaceCandidateDto> first = List.of(
				t1(), f1(), food(F2_ID, 0.5), s1(), sightseeing(S2_ID, 0.6));
		List<PlaceCandidateDto> second = List.of(
				s1(), f1(), t1(), sightseeing(S2_ID, 0.6), food(F2_ID, 0.5));

		TimelineDto firstPlan = engine().plan(input(first, END), uniformMatrix(first));
		TimelineDto secondPlan = engine().plan(input(second, END), uniformMatrix(second));

		assertThat(firstPlan.slots()).isNotEmpty();
		assertThat(secondPlan).isEqualTo(firstPlan);
	}
}
