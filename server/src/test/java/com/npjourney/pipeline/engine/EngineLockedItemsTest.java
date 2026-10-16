package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.END;
import static com.npjourney.pipeline.engine.EngineFixtures.END_LATE;
import static com.npjourney.pipeline.engine.EngineFixtures.F1_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.O;
import static com.npjourney.pipeline.engine.EngineFixtures.S1_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.START;
import static com.npjourney.pipeline.engine.EngineFixtures.T1_ID;
import static com.npjourney.pipeline.engine.EngineFixtures.at;
import static com.npjourney.pipeline.engine.EngineFixtures.b0Candidates;
import static com.npjourney.pipeline.engine.EngineFixtures.categories;
import static com.npjourney.pipeline.engine.EngineFixtures.engine;
import static com.npjourney.pipeline.engine.EngineFixtures.f1;
import static com.npjourney.pipeline.engine.EngineFixtures.mealCandidates;
import static com.npjourney.pipeline.engine.EngineFixtures.poi;
import static com.npjourney.pipeline.engine.EngineFixtures.refIds;
import static com.npjourney.pipeline.engine.EngineFixtures.s1;
import static com.npjourney.pipeline.engine.EngineFixtures.schedule;
import static com.npjourney.pipeline.engine.EngineFixtures.staminaCandidates;
import static com.npjourney.pipeline.engine.EngineFixtures.stays;
import static com.npjourney.pipeline.engine.EngineFixtures.tourMinutes;
import static com.npjourney.pipeline.engine.EngineFixtures.uniformMatrix;
import static com.npjourney.pipeline.engine.EngineFixtures.withLeg;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.engine.EngineFixtures.RecordingWeights;
import com.npjourney.pipeline.engine.EngineRuleProperties.StaminaLimit;
import java.lang.reflect.Method;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 엔진 lockedItems(재계획 동결 구간) 규칙 ENG-LK-01~08 (AC-RP-L1~L10). Spring 없는 순수 단위 테스트다.
 * "유효 고정 슬롯" 은 departure ≤ startTime 인 lockedItems 이고, 고정 슬롯이 없으면 기존 경로 그대로여야 한다.
 * 기존 엔진 테스트(JourneyEngineContractTest AC-L1 등)는 이 파일이 대신하지 않고 그대로 통과해야 한다.
 */
@DisplayName("JourneyEngine lockedItems (AC-RP-L1~L10, ENG-LK-01~08)")
class EngineLockedItemsTest {

	private static final String LOCKED_NAME_PREFIX = "고정";
	private static final long LOCKED_TRAIL_ID = 777L;
	private static final long LOCKED_EXPERIENCE_ID = 778L;
	private static final long LOCKED_FOOD_ID = 998L;

	// ---- 도우미 ----

	/** 고정 슬롯. 좌표는 후보·출발지와 겹치지 않는다(행렬에 없다). 체류 = departure - arrival. */
	private static TimelineSlotDto locked(int seqNo, PlaceType type, long refId, PlaceCategory category,
			OffsetDateTime arrival, OffsetDateTime departure, Integer travelToNextMin) {
		int stay = (int) Duration.between(arrival, departure).toMinutes();
		return new TimelineSlotDto(seqNo, type, refId, LOCKED_NAME_PREFIX + refId, category,
				new GeoPointDto(36.5 + 0.001 * refId, 128.0), arrival, departure, stay, travelToNextMin, false,
				null, null);
	}

	private static TimelineSlotDto locked(int seqNo, long refId, PlaceCategory category, String arrival,
			String departure, Integer travelToNextMin) {
		return locked(seqNo, PlaceType.LOCAL_POI, refId, category, at(arrival), at(departure), travelToNextMin);
	}

	private static PlanInputDto input(List<PlaceCandidateDto> candidates, OffsetDateTime start, OffsetDateTime end,
			StaminaLevel stamina, List<TimelineSlotDto> lockedItems) {
		return new PlanInputDto(candidates, O, start, end, null, null, TransportType.PRIVATE_CAR, WalkLevel.NORMAL,
				stamina, null, lockedItems);
	}

	private static TimelineDto plan(List<PlaceCandidateDto> candidates, OffsetDateTime start, OffsetDateTime end,
			StaminaLevel stamina, List<TimelineSlotDto> lockedItems) {
		return engine().plan(input(candidates, start, end, stamina, lockedItems), uniformMatrix(candidates));
	}

	private static TimelineDto plan(List<PlaceCandidateDto> candidates, OffsetDateTime end,
			List<TimelineSlotDto> lockedItems) {
		return plan(candidates, START, end, null, lockedItems);
	}

	// ---- L1: 기존 결과 불변 (ENG-LK-01) ----

	@Test
	@DisplayName("AC-RP-L1 lockedItems 가 null·[]·무효 슬롯뿐이면 기존 시나리오(b0·ME2·ST1)의 결과가 미지정과 equals")
	void emptyOrInvalidLockedItemsEqualUnspecified() {
		TimelineSlotDto afterStart = locked(1, 999L, PlaceCategory.FOOD, "09:30", "10:30", null);
		TimelineSlotDto justAfterStart = locked(2, 998L, PlaceCategory.TRAIL, "09:01", "09:31", null);
		List<List<TimelineSlotDto>> neverFixed = List.of(List.of(), List.of(afterStart),
				List.of(afterStart, justAfterStart));

		record Scenario(String name, List<PlaceCandidateDto> candidates, OffsetDateTime end, StaminaLevel stamina) {
		}
		List<Scenario> scenarios = List.of(
				new Scenario("b0", b0Candidates(), END, null),
				new Scenario("ME2 식사 삽입", mealCandidates(), END_LATE, null),
				new Scenario("ST1 LIGHT 체류 축소", staminaCandidates(), END_LATE, StaminaLevel.LIGHT));

		for (Scenario scenario : scenarios) {
			TimelineDto expected = plan(scenario.candidates(), START, scenario.end(), scenario.stamina(), null);
			assertThat(expected.slots()).as(scenario.name()).isNotEmpty();
			for (List<TimelineSlotDto> locked : neverFixed) {
				assertThat(plan(scenario.candidates(), START, scenario.end(), scenario.stamina(), locked))
						.as("%s lockedItems=%s", scenario.name(), locked).isEqualTo(expected);
			}
		}
	}

	// ---- L2: 후보 제외 (ENG-LK-02) ----

	@Test
	@DisplayName("AC-RP-L2 고정 슬롯과 같은 (placeType, placeRefId) 후보는 weightOf 를 부르지 않고 나머지는 후보당 1회다")
	void lockedPlaceIsExcludedBeforeScoring() {
		RecordingWeights weights = RecordingWeights.neutral();
		TimelineSlotDto fixedTrail = locked(1, PlaceType.PARK_COURSE, T1_ID, PlaceCategory.TRAIL, at("07:30"),
				at("09:00"), null);
		List<PlaceCandidateDto> candidates = b0Candidates();

		TimelineDto timeline = engine(weights).plan(input(candidates, START, END, null, List.of(fixedTrail)),
				uniformMatrix(candidates));

		assertThat(weights.calls()).doesNotContain("PARK_COURSE:" + T1_ID)
				.containsExactlyInAnyOrder("LOCAL_POI:" + S1_ID, "LOCAL_POI:" + F1_ID);
		assertThat(refIds(timeline)).doesNotContain(T1_ID);
	}

	@Test
	@DisplayName("AC-RP-L2 이미 방문한 FOOD 장소는 식사 삽입 후보에서도 빠진다(고정 FOOD 가 같은 장소를 다시 삽입하지 않는다)")
	void lockedFoodPlaceIsNotReinsertedByMealPlanner() {
		PlaceCandidateDto lockedFood = poi(LOCKED_FOOD_ID, PlaceCategory.FOOD, 0.95, 60);
		List<PlaceCandidateDto> candidates = List.of(s1(), lockedFood, f1());
		TimelineSlotDto fixedFood = locked(1, LOCKED_FOOD_ID, PlaceCategory.FOOD, "07:00", "08:00", null);

		TimelineDto timeline = plan(candidates, at("13:00"), at("16:00"), null, List.of(fixedFood));

		assertThat(refIds(timeline)).as("점심 창에 삽입되는 FOOD 는 고정된 장소가 아니라 F1 이다")
				.containsExactly(F1_ID, S1_ID);
		assertThat(refIds(timeline)).doesNotContain(LOCKED_FOOD_ID);
	}

	// ---- L3: 카테고리 건너뜀 (ENG-LK-03) ----

	@Test
	@DisplayName("AC-RP-L3 고정 TRAIL → 결과에 TRAIL 슬롯이 없고 나머지는 FOOD→SIGHTSEEING 순서 그대로다")
	void lockedTrailCategoryIsSkipped() {
		TimelineSlotDto fixedTrail = locked(1, LOCKED_TRAIL_ID, PlaceCategory.TRAIL, "07:30", "09:00", null);

		TimelineDto timeline = plan(b0Candidates(), END, List.of(fixedTrail));

		assertThat(categories(timeline)).containsExactly(PlaceCategory.FOOD, PlaceCategory.SIGHTSEEING);
		assertThat(schedule(timeline)).containsExactly("11 09:10~10:10", "21 10:20~11:20");
	}

	@Test
	@DisplayName("AC-RP-L3 고정 SIGHTSEEING → 결과에 SIGHTSEEING 슬롯이 없고 TRAIL→FOOD 순서 그대로다")
	void lockedSightseeingCategoryIsSkipped() {
		TimelineSlotDto fixedSight = locked(1, 779L, PlaceCategory.SIGHTSEEING, "07:30", "09:00", null);

		TimelineDto timeline = plan(b0Candidates(), END, List.of(fixedSight));

		assertThat(categories(timeline)).containsExactly(PlaceCategory.TRAIL, PlaceCategory.FOOD);
		assertThat(schedule(timeline)).containsExactly("1 09:10~10:40", "11 10:50~11:50");
	}

	@Test
	@DisplayName("AC-RP-L3 6개 카테고리 후보에서 TRAIL 만 고정이면 나머지 5개가 FOOD→SIGHTSEEING→EXPERIENCE→COMMERCIAL→LODGING 순이다")
	void remainingCategoriesKeepCategoryOrder() {
		TimelineSlotDto fixedTrail = locked(1, LOCKED_TRAIL_ID, PlaceCategory.TRAIL, "07:30", "09:00", null);

		TimelineDto timeline = plan(staminaCandidates(), END_LATE, List.of(fixedTrail));

		assertThat(categories(timeline)).containsExactly(PlaceCategory.FOOD, PlaceCategory.SIGHTSEEING,
				PlaceCategory.EXPERIENCE, PlaceCategory.COMMERCIAL, PlaceCategory.LODGING);
	}

	// ---- L4: 식사 중복 없음 (ENG-LK-04) ----

	/** 후보 [S1, F1], 현재 13:00, 마감 16:00 → 점심 창(11:30~13:30)만 적용 대상(13:00~13:30 = 30분). */
	private static final List<PlaceCandidateDto> LUNCH_CANDIDATES = List.of(s1(), f1());

	@Test
	@DisplayName("AC-RP-L4 점심 창과 겹치는 고정 FOOD(12:00~13:00)가 있으면 그 창에 FOOD 를 삽입하지 않는다")
	void fixedFoodOverlappingLunchWindowPreventsInsertion() {
		TimelineSlotDto fixedFood = locked(1, LOCKED_FOOD_ID, PlaceCategory.FOOD, "12:00", "13:00", null);

		TimelineDto timeline = plan(LUNCH_CANDIDATES, at("13:00"), at("16:00"), null, List.of(fixedFood));

		assertThat(categories(timeline)).doesNotContain(PlaceCategory.FOOD);
		assertThat(schedule(timeline)).containsExactly("21 13:10~14:10");
	}

	@Test
	@DisplayName("AC-RP-L4 대조: 점심 창과 겹치지 않는 고정 FOOD(07:00~08:00)면 같은 입력에서 점심 창에 FOOD 가 삽입된다")
	void fixedFoodOutsideLunchWindowStillAllowsInsertion() {
		TimelineSlotDto fixedFood = locked(1, LOCKED_FOOD_ID, PlaceCategory.FOOD, "07:00", "08:00", null);

		TimelineDto timeline = plan(LUNCH_CANDIDATES, at("13:00"), at("16:00"), null, List.of(fixedFood));

		assertThat(schedule(timeline)).containsExactly("11 13:10~14:10", "21 14:20~15:20");
	}

	@Test
	@DisplayName("AC-RP-L4 점심 창을 고정 FOOD 가 덮어도 저녁 창은 새 구간에서 삽입될 수 있다")
	void dinnerWindowCanStillBeInsertedAfterFixedLunch() {
		PlaceCandidateDto longSightseeing = poi(S1_ID, PlaceCategory.SIGHTSEEING, 0.7, 240);
		TimelineSlotDto fixedFood = locked(1, LOCKED_FOOD_ID, PlaceCategory.FOOD, "12:00", "13:00", null);

		TimelineDto timeline = plan(List.of(longSightseeing, f1()), at("13:00"), at("21:00"), null,
				List.of(fixedFood));

		assertThat(schedule(timeline)).containsExactly("21 13:10~17:10", "11 17:20~18:20");
	}

	// ---- L5: 총 탐방 상한 (ENG-LK-05) ----

	/** LIGHT(maxTour 300). 고정 체류 120+100, 고정 사이 이동 20 → 240. 마지막 고정 슬롯의 이동(25)은 연결 구간이라 제외. */
	private static List<TimelineSlotDto> lockedWithBetweenTravel() {
		return List.of(
				locked(1, LOCKED_TRAIL_ID, PlaceCategory.TRAIL, "05:00", "07:00", 20),
				locked(2, LOCKED_EXPERIENCE_ID, PlaceCategory.EXPERIENCE, "07:20", "09:00", 25));
	}

	private static final List<PlaceCandidateDto> LIGHT_CANDIDATES = List.of(s1(), f1());

	@Test
	@DisplayName("AC-RP-L5 LIGHT 총 탐방 300 에서 고정 체류 220 + 고정 사이 이동 20 을 빼면 새 구간 탐방 ≤ 60 이다(마지막 이동 25 는 제외)")
	void tourLimitSubtractsFixedStayAndBetweenFixedTravel() {
		TimelineDto baseline = plan(LIGHT_CANDIDATES, START, END, StaminaLevel.LIGHT, null);
		assertThat(baseline.slots()).as("고정이 없으면 두 곳 모두 들어간다(대조)").hasSize(2);

		TimelineDto timeline = plan(LIGHT_CANDIDATES, START, END, StaminaLevel.LIGHT, lockedWithBetweenTravel());

		assertThat(tourMinutes(timeline)).isLessThanOrEqualTo(60);
		assertThat(refIds(timeline)).containsExactly(F1_ID);
		assertThat(stays(timeline)).as("마지막 고정 슬롯 이동 25 를 빼면 체류가 35 로 줄어든다").containsExactly(60);
	}

	@Test
	@DisplayName("AC-RP-L5 고정 체류 합이 상한(300) 이상이면 새 슬롯이 0개다(정확히 상한·상한 초과)")
	void fixedStayAtOrAboveLimitLeavesNoNewSlots() {
		List<TimelineSlotDto> exactlyLimit = List.of(
				locked(1, LOCKED_TRAIL_ID, PlaceCategory.TRAIL, "04:00", "07:20", null),
				locked(2, LOCKED_EXPERIENCE_ID, PlaceCategory.EXPERIENCE, "07:20", "09:00", null));
		List<TimelineSlotDto> overLimit = List.of(
				locked(1, LOCKED_TRAIL_ID, PlaceCategory.TRAIL, "03:50", "08:00", null),
				locked(2, LOCKED_EXPERIENCE_ID, PlaceCategory.EXPERIENCE, "07:20", "09:00", null));

		assertThat(plan(LIGHT_CANDIDATES, START, END, StaminaLevel.LIGHT, exactlyLimit).slots()).isEmpty();
		assertThat(plan(LIGHT_CANDIDATES, START, END, StaminaLevel.LIGHT, overLimit).slots()).isEmpty();
	}

	// ---- L6: 출력 형태 (ENG-LK-06) ----

	@Test
	@DisplayName("AC-RP-L6 출력에는 고정 슬롯이 없고 seqNo 1..n, departure=startTime, originTravelMin 은 origin→첫 슬롯, returnArrival ≤ endTime")
	void outputContainsOnlyNewSlots() {
		List<PlaceCandidateDto> candidates = b0Candidates();
		TimelineSlotDto fixedTrail = locked(5, LOCKED_TRAIL_ID, PlaceCategory.TRAIL, "07:30", "09:00", null);
		TravelTimeMatrix matrix = withLeg(uniformMatrix(candidates), O, f1().point(), 17);

		TimelineDto timeline = engine().plan(input(candidates, START, END, null, List.of(fixedTrail)), matrix);

		assertThat(refIds(timeline)).containsExactly(F1_ID, S1_ID).doesNotContain(LOCKED_TRAIL_ID);
		assertThat(timeline.slots()).extracting(TimelineSlotDto::seqNo).containsExactly(1, 2);
		assertThat(timeline.departure()).isEqualTo(START);
		assertThat(timeline.originTravelMin()).isEqualTo(17);
		assertThat(timeline.slots().get(0).arrival()).isEqualTo(START.plusMinutes(17));
		assertThat(timeline.returnArrival()).isEqualTo(at("11:37"));
		assertThat(timeline.returnArrival()).isBeforeOrEqualTo(END);
	}

	// ---- L7: 결정론 (ENG-LK-07) ----

	@Test
	@DisplayName("AC-RP-L7 같은 입력은 두 번(새로 만든 입력 포함) equals 이고, 고정 슬롯 목록의 순서를 바꿔도 결과가 같다")
	void deterministicAndIndependentOfLockedOrder() {
		List<TimelineSlotDto> ordered = lockedWithBetweenTravel();
		List<TimelineSlotDto> reversed = new ArrayList<>(ordered);
		java.util.Collections.reverse(reversed);

		TimelineDto first = plan(LIGHT_CANDIDATES, START, END, StaminaLevel.LIGHT, ordered);
		TimelineDto second = plan(LIGHT_CANDIDATES, START, END, StaminaLevel.LIGHT, lockedWithBetweenTravel());
		TimelineDto swapped = plan(LIGHT_CANDIDATES, START, END, StaminaLevel.LIGHT, reversed);

		assertThat(first.slots()).as("고정이 반영된 결과여야 순서 무관 검증이 의미 있다").hasSize(1);
		assertThat(second).isEqualTo(first);
		assertThat(swapped).isEqualTo(first);
	}

	// ---- L8: 유효 슬롯 경계 (ENG-LK-08) ----

	@Test
	@DisplayName("AC-RP-L8 departure == startTime 인 슬롯은 고정으로 인정된다(TRAIL 이 건너뛰어진다)")
	void slotDepartingExactlyAtStartIsFixed() {
		TimelineSlotDto atBoundary = locked(1, LOCKED_TRAIL_ID, PlaceCategory.TRAIL, "07:30", "09:00", null);

		TimelineDto timeline = plan(b0Candidates(), END, List.of(atBoundary));

		assertThat(categories(timeline)).doesNotContain(PlaceCategory.TRAIL);
	}

	@Test
	@DisplayName("AC-RP-L8 departure 가 startTime 보다 1분 늦으면 무시되고 결과가 lockedItems=[] 와 equals 이다")
	void slotDepartingOneMinuteAfterStartIsIgnored() {
		TimelineSlotDto oneMinuteLate = locked(1, LOCKED_TRAIL_ID, PlaceCategory.TRAIL, "07:30", "09:01", null);

		TimelineDto timeline = plan(b0Candidates(), END, List.of(oneMinuteLate));

		assertThat(timeline).isEqualTo(plan(b0Candidates(), END, List.of()));
		assertThat(categories(timeline)).contains(PlaceCategory.TRAIL);
	}

	@Test
	@DisplayName("AC-RP-L8 유효·무효 슬롯이 섞이면 유효한 것만 고정이다(무효 FOOD 는 무시, 유효 TRAIL 은 고정)")
	void onlyValidSlotsAreFixedWhenMixed() {
		TimelineSlotDto valid = locked(1, LOCKED_TRAIL_ID, PlaceCategory.TRAIL, "07:30", "09:00", null);
		TimelineSlotDto invalid = locked(2, LOCKED_FOOD_ID, PlaceCategory.FOOD, "09:10", "10:10", null);

		TimelineDto timeline = plan(b0Candidates(), END, List.of(valid, invalid));

		assertThat(categories(timeline)).containsExactly(PlaceCategory.FOOD, PlaceCategory.SIGHTSEEING);
		assertThat(refIds(timeline)).containsExactly(F1_ID, S1_ID);
	}

	// ---- L9·L10: 구조·MealPlanner 기존 경로 ----

	@Test
	@DisplayName("AC-RP-L9 JourneyEngine 의 public 표면은 그대로다(생성자 2개, public 메서드 plan 하나)")
	void engineSurfaceIsUnchanged() {
		assertThat(JourneyEngine.class.getConstructors()).hasSize(2);
		List<String> publicMethods = Arrays.stream(JourneyEngine.class.getDeclaredMethods())
				.filter(method -> java.lang.reflect.Modifier.isPublic(method.getModifiers()))
				.map(Method::getName).toList();
		assertThat(publicMethods).containsExactly("plan");
	}

	private record MealSetup(MealPlanner planner, PlanInputDto input, List<CategoryRanking> rankings,
			FittedPlan fitted, TravelTimeMatrix matrix, StaminaLimit limit) {
	}

	private static MealSetup mealSetup() {
		StayTimePolicy policy = new StayTimePolicy(StayTimeProperties.defaults());
		EngineRuleProperties rules = EngineRuleProperties.defaults();
		TimeslotAssigner assigner = new TimeslotAssigner(policy);
		ConstraintValidator validator = new ConstraintValidator();
		List<PlaceCandidateDto> candidates = mealCandidates();
		PlanInputDto input = input(candidates, START, END_LATE, null, null);
		TravelTimeMatrix matrix = uniformMatrix(candidates);
		JourneySequencer sequencer = new JourneySequencer();
		List<CategoryRanking> rankings = sequencer.rank(candidates.stream()
				.map(candidate -> new ScoredCandidate(candidate, candidate.score())).toList());
		StaminaLimit limit = new StaminaPolicy(rules).limitOf(null);
		List<RankedVisit> selected = sequencer.selectRanked(O, rankings, matrix, limit.maxLegTravelMin());
		FittedPlan fitted = new ConstraintFitter(assigner, validator, policy).fit(input, selected, matrix, limit);
		return new MealSetup(new MealPlanner(assigner, validator, policy, rules), input, rankings, fitted, matrix,
				limit);
	}

	@Test
	@DisplayName("AC-RP-L10 MealPlanner 5인자 insertMeals 는 6인자(고정 슬롯 빈 목록)와 같은 결과이고 ME2 점심 삽입을 한다")
	void fiveArgInsertMealsDelegatesWithEmptyFixedSlots() {
		MealSetup setup = mealSetup();

		FittedPlan fiveArg = setup.planner().insertMeals(setup.input(), setup.rankings(), setup.fitted(),
				setup.matrix(), setup.limit());
		FittedPlan sixArg = setup.planner().insertMeals(setup.input(), setup.rankings(), setup.fitted(),
				setup.matrix(), setup.limit(), List.of());

		assertThat(sixArg).isEqualTo(fiveArg);
		assertThat(schedule(fiveArg.timeline())).isEqualTo(EngineFixtures.ME2_INSERTED);
	}

	@Test
	@DisplayName("AC-RP-L10 6인자 insertMeals: 점심 창과 겹치는 고정 FOOD 가 주어지면 그 창에 삽입하지 않는다(ME2_BASE 그대로)")
	void sixArgInsertMealsSkipsWindowCoveredByFixedFood() {
		MealSetup setup = mealSetup();
		TimelineSlotDto fixedFood = locked(1, LOCKED_FOOD_ID, PlaceCategory.FOOD, "12:00", "13:00", null);

		FittedPlan result = setup.planner().insertMeals(setup.input(), setup.rankings(), setup.fitted(),
				setup.matrix(), setup.limit(), List.of(fixedFood));

		assertThat(schedule(result.timeline())).isEqualTo(EngineFixtures.ME2_BASE);
		assertThat(result).isEqualTo(setup.fitted());
	}

	@Test
	@DisplayName("AC-RP-L10 MealPlanner 는 insertMeals 5인자·6인자 오버로드를 모두 가진다")
	void mealPlannerKeepsBothOverloads() {
		List<Integer> parameterCounts = Arrays.stream(MealPlanner.class.getDeclaredMethods())
				.filter(method -> method.getName().equals("insertMeals"))
				.map(Method::getParameterCount).sorted().toList();

		assertThat(parameterCounts).containsExactly(5, 6);
	}
}
