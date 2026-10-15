package com.npjourney.journey.replan;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.Difficulty;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.journey.integration.EditFixtures;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.orchestration.PlanInputAssembler;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

/**
 * ReplanIntentResolver.resolve(AC-RP-I1~I7): 사유 코드 → PlanInputDto 조정값. 순수 Java(포트·시계·Spring 없음)이고
 * 입력을 바꾸지 않으며, 후보 순서를 보존하고, 같은 집합은 입력 순서·중복과 무관하게 같은 결과다.
 */
@DisplayName("ReplanIntentResolver (AC-RP-I1~I7, 순수 단위)")
class ReplanIntentResolverTest {

	private static final OffsetDateTime START = ReplanFixtures.at("11:10");
	private static final OffsetDateTime END = ReplanFixtures.at("18:00");
	private static final GeoPointDto ORIGIN = ReplanFixtures.CURRENT_POINT;
	private static final GeoPointDto RETURN_POINT = EditFixtures.ORIGIN;

	// ---- 도우미 ----

	private static PlaceCandidateDto place(long refId, PlaceCategory category, Difficulty difficulty) {
		PlaceType type = category == PlaceCategory.TRAIL ? PlaceType.PARK_COURSE : PlaceType.LOCAL_POI;
		return ReplanFixtures.candidate(refId, type, category, difficulty, 0.5, 30, null, (int) (refId % 90));
	}

	private static TimelineSlotDto lockedSlot() {
		return ReplanFixtures.slotOf(1, place(777L, PlaceCategory.FOOD, null), "09:00", "10:00", 10, false);
	}

	private static PlanInputDto base(WalkLevel walk, Integer restMin, TransportType transport,
			List<PlaceCandidateDto> candidates) {
		return new PlanInputDto(candidates, ORIGIN, START, END, RETURN_POINT, restMin, transport, walk,
				StaminaLevel.ACTIVE, "가족", List.of(lockedSlot()));
	}

	private static PlanInputDto base(WalkLevel walk, List<PlaceCandidateDto> candidates) {
		return base(walk, 15, TransportType.PRIVATE_CAR, candidates);
	}

	/** base 의 모든 필드를 그대로 두고 일부만 바꾼 기대값. */
	private static PlanInputDto expected(PlanInputDto base, List<PlaceCandidateDto> candidates, Integer restMin,
			TransportType transport, WalkLevel walk) {
		return new PlanInputDto(candidates, base.origin(), base.startTime(), base.endTime(), base.returnPoint(),
				restMin, transport, walk, base.staminaLevel(), base.companion(), base.lockedItems());
	}

	private static List<ReplanReason> codes(ReplanReason... values) {
		return Arrays.asList(values);
	}

	private static List<Long> refIds(PlanInputDto input) {
		return input.candidates().stream().map(PlaceCandidateDto::placeRefId).toList();
	}

	// ---- I1: REDUCE_WALK ----

	private static List<PlaceCandidateDto> difficultyPool() {
		return List.of(
				place(1L, PlaceCategory.TRAIL, Difficulty.EASY),
				place(2L, PlaceCategory.TRAIL, Difficulty.NORMAL),
				place(3L, PlaceCategory.TRAIL, Difficulty.HARD),
				place(4L, PlaceCategory.FOOD, null),
				place(5L, PlaceCategory.TRAIL, Difficulty.NORMAL));
	}

	@Test
	@DisplayName("AC-RP-I1 HARD → NORMAL: walkLevel 한 단계 하향, 난이도가 NORMAL 초과(HARD)인 후보만 빠지고 null(POI)은 통과, 순서 보존")
	void reduceWalkFromHard() {
		PlanInputDto base = base(WalkLevel.HARD, difficultyPool());

		PlanInputDto result = ReplanIntentResolver.resolve(codes(ReplanReason.REDUCE_WALK), base);

		assertThat(result.walkLevel()).isEqualTo(WalkLevel.NORMAL);
		assertThat(refIds(result)).containsExactly(1L, 2L, 4L, 5L);
		assertThat(result).isEqualTo(expected(base, result.candidates(), 15, TransportType.PRIVATE_CAR,
				WalkLevel.NORMAL));
	}

	@Test
	@DisplayName("AC-RP-I1 NORMAL → EASY: EASY 와 난이도 없음(null)만 남고 다른 필드(lockedItems·시각·restMin 등)는 불변이다")
	void reduceWalkFromNormal() {
		PlanInputDto base = base(WalkLevel.NORMAL, difficultyPool());

		PlanInputDto result = ReplanIntentResolver.resolve(codes(ReplanReason.REDUCE_WALK), base);

		assertThat(result.walkLevel()).isEqualTo(WalkLevel.EASY);
		assertThat(refIds(result)).containsExactly(1L, 4L);
		assertThat(result).isEqualTo(expected(base, result.candidates(), 15, TransportType.PRIVATE_CAR,
				WalkLevel.EASY));
		assertThat(result.lockedItems()).isEqualTo(base.lockedItems());
	}

	@Test
	@DisplayName("AC-RP-I1 EASY → EASY: 낮출 단계가 없어 walkLevel 은 그대로이고 후보는 EASY·null 만 남는다")
	void reduceWalkFromEasyStaysEasy() {
		PlanInputDto base = base(WalkLevel.EASY, difficultyPool());

		PlanInputDto result = ReplanIntentResolver.resolve(codes(ReplanReason.REDUCE_WALK), base);

		assertThat(result.walkLevel()).isEqualTo(WalkLevel.EASY);
		assertThat(refIds(result)).containsExactly(1L, 4L);
	}

	@Test
	@DisplayName("AC-RP-I1 REDUCE_WALK 로 후보가 모두 걸러지면 폴백 없이 빈 목록이다(상위에서 400)")
	void reduceWalkCanEmptyTheCandidates() {
		PlanInputDto base = base(WalkLevel.NORMAL, List.of(place(2L, PlaceCategory.TRAIL, Difficulty.NORMAL)));

		PlanInputDto result = ReplanIntentResolver.resolve(codes(ReplanReason.REDUCE_WALK), base);

		assertThat(result.candidates()).isEmpty();
	}

	// ---- I2: ADD_REST ----

	@ParameterizedTest(name = "[{index}] restMin {0} → {1}")
	@CsvSource(value = {"null, 30", "0, 30", "15, 30", "30, 30", "45, 45"}, nullValues = "null")
	@DisplayName("AC-RP-I2 ADD_REST: restMin = max(현재 ?? 0, OFTEN_REST_MIN(30)), 다른 필드는 불변")
	void addRestRaisesRestMinToAtLeastOften(Integer current, Integer expectedRest) {
		PlanInputDto base = base(WalkLevel.NORMAL, current, TransportType.PRIVATE_CAR, difficultyPool());

		PlanInputDto result = ReplanIntentResolver.resolve(codes(ReplanReason.ADD_REST), base);

		assertThat(PlanInputAssembler.OFTEN_REST_MIN).isEqualTo(30);
		assertThat(result.restMin()).isEqualTo(expectedRest);
		assertThat(result).isEqualTo(expected(base, base.candidates(), expectedRest, TransportType.PRIVATE_CAR,
				WalkLevel.NORMAL));
	}

	// ---- I3: PREFER_TRANSIT ----

	@Test
	@DisplayName("AC-RP-I3 PREFER_TRANSIT: PRIVATE_CAR → PUBLIC_TRANSPORT, 이미 대중교통이면 그대로, 다른 필드 불변")
	void preferTransitSwitchesTransport() {
		PlanInputDto car = base(WalkLevel.NORMAL, 15, TransportType.PRIVATE_CAR, difficultyPool());
		PlanInputDto transit = base(WalkLevel.NORMAL, 15, TransportType.PUBLIC_TRANSPORT, difficultyPool());

		PlanInputDto fromCar = ReplanIntentResolver.resolve(codes(ReplanReason.PREFER_TRANSIT), car);
		PlanInputDto fromTransit = ReplanIntentResolver.resolve(codes(ReplanReason.PREFER_TRANSIT), transit);

		assertThat(fromCar.transport()).isEqualTo(TransportType.PUBLIC_TRANSPORT);
		assertThat(fromCar).isEqualTo(expected(car, car.candidates(), 15, TransportType.PUBLIC_TRANSPORT,
				WalkLevel.NORMAL));
		assertThat(fromTransit).isEqualTo(transit);
	}

	// ---- I4: DELAY ----

	@Test
	@DisplayName("AC-RP-I4 DELAY 단독이면 추가 조정이 없어 입력과 equals 이다(startTime 은 이미 currentTime)")
	void delayAloneChangesNothing() {
		PlanInputDto base = base(WalkLevel.NORMAL, difficultyPool());

		assertThat(ReplanIntentResolver.resolve(codes(ReplanReason.DELAY), base)).isEqualTo(base);
	}

	// ---- I5: WEATHER ----

	@Test
	@DisplayName("AC-RP-I5 WEATHER: TRAIL·SIGHTSEEING 후보가 빠지고 FOOD·EXPERIENCE 등은 남는다(순서 보존)")
	void weatherRemovesOutdoorCategories() {
		PlanInputDto base = base(WalkLevel.NORMAL, List.of(
				place(1L, PlaceCategory.TRAIL, Difficulty.EASY),
				place(2L, PlaceCategory.FOOD, null),
				place(3L, PlaceCategory.SIGHTSEEING, null),
				place(4L, PlaceCategory.EXPERIENCE, null),
				place(5L, PlaceCategory.COMMERCIAL, null)));

		PlanInputDto result = ReplanIntentResolver.resolve(codes(ReplanReason.WEATHER), base);

		assertThat(refIds(result)).containsExactly(2L, 4L, 5L);
		assertThat(result).isEqualTo(expected(base, result.candidates(), 15, TransportType.PRIVATE_CAR,
				WalkLevel.NORMAL));
	}

	@Test
	@DisplayName("AC-RP-I5 WEATHER 적용 후 0건이면(후보가 TRAIL·SIGHTSEEING 뿐) 제외하지 않고 필터 적용 전 목록 그대로다(폴백)")
	void weatherFallsBackWhenEverythingWouldBeRemoved() {
		PlanInputDto base = base(WalkLevel.NORMAL, List.of(
				place(1L, PlaceCategory.TRAIL, Difficulty.EASY),
				place(3L, PlaceCategory.SIGHTSEEING, null)));

		PlanInputDto result = ReplanIntentResolver.resolve(codes(ReplanReason.WEATHER), base);

		assertThat(result).isEqualTo(base);
	}

	@Test
	@DisplayName("AC-RP-I5 FOOD 만 있으면 WEATHER 로 바뀌는 것이 없다")
	void weatherKeepsFoodOnlyPool() {
		PlanInputDto base = base(WalkLevel.NORMAL, List.of(place(2L, PlaceCategory.FOOD, null)));

		assertThat(ReplanIntentResolver.resolve(codes(ReplanReason.WEATHER), base)).isEqualTo(base);
	}

	// ---- I6: 합성·순서 ----

	@Test
	@DisplayName("AC-RP-I6 같은 집합은 코드의 입력 순서·중복과 무관하게 같은 결과다")
	void sameSetGivesSameResultRegardlessOfOrderAndDuplicates() {
		PlanInputDto base = base(WalkLevel.HARD, null, TransportType.PRIVATE_CAR, List.of(
				place(1L, PlaceCategory.TRAIL, Difficulty.HARD),
				place(2L, PlaceCategory.TRAIL, Difficulty.EASY),
				place(3L, PlaceCategory.FOOD, null),
				place(4L, PlaceCategory.SIGHTSEEING, null),
				place(5L, PlaceCategory.EXPERIENCE, null)));

		PlanInputDto ordered = ReplanIntentResolver.resolve(codes(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST,
				ReplanReason.PREFER_TRANSIT, ReplanReason.WEATHER), base);
		PlanInputDto shuffled = ReplanIntentResolver.resolve(codes(ReplanReason.WEATHER, ReplanReason.ADD_REST,
				ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST, ReplanReason.PREFER_TRANSIT), base);

		assertThat(shuffled).isEqualTo(ordered);
		assertThat(ordered.walkLevel()).isEqualTo(WalkLevel.NORMAL);
		assertThat(ordered.restMin()).isEqualTo(30);
		assertThat(ordered.transport()).isEqualTo(TransportType.PUBLIC_TRANSPORT);
		assertThat(refIds(ordered)).containsExactly(3L, 5L);
	}

	@Test
	@DisplayName("AC-RP-I6 REDUCE_WALK 적용 후 목록에서 WEATHER 를 적용한다: 폴백은 REDUCE_WALK 적용 후 목록으로 돌아간다")
	void weatherFallbackReturnsToListAfterReduceWalk() {
		PlanInputDto base = base(WalkLevel.NORMAL, List.of(
				place(1L, PlaceCategory.TRAIL, Difficulty.NORMAL),
				place(3L, PlaceCategory.SIGHTSEEING, null)));

		PlanInputDto result = ReplanIntentResolver.resolve(codes(ReplanReason.REDUCE_WALK, ReplanReason.WEATHER),
				base);

		assertThat(refIds(result)).as("WEATHER 폴백이 원래 목록(1, 3)이 아니라 REDUCE_WALK 적용 후 목록(3)이다")
				.containsExactly(3L);
	}

	@Test
	@DisplayName("AC-RP-I6 REDUCE_WALK 로 0건이면 WEATHER 폴백 없이 0건이다")
	void reduceWalkEmptyStaysEmptyWithWeather() {
		PlanInputDto base = base(WalkLevel.NORMAL, List.of(place(1L, PlaceCategory.TRAIL, Difficulty.NORMAL)));

		PlanInputDto result = ReplanIntentResolver.resolve(codes(ReplanReason.REDUCE_WALK, ReplanReason.WEATHER),
				base);

		assertThat(result.candidates()).isEmpty();
	}

	// ---- I7: 순수성 ----

	@Test
	@DisplayName("AC-RP-I7 입력 PlanInputDto 는 바뀌지 않고, 같은 입력은 두 번 호출해도 equals 이다")
	void resolveIsPureAndDeterministic() {
		PlanInputDto base = base(WalkLevel.NORMAL, difficultyPool());
		PlanInputDto snapshot = base(WalkLevel.NORMAL, difficultyPool());
		List<ReplanReason> all = codes(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST, ReplanReason.PREFER_TRANSIT,
				ReplanReason.DELAY, ReplanReason.WEATHER);

		PlanInputDto first = ReplanIntentResolver.resolve(all, base);
		PlanInputDto second = ReplanIntentResolver.resolve(all, base);

		assertThat(base).isEqualTo(snapshot);
		assertThat(second).isEqualTo(first);
		assertThat(first).isNotSameAs(base);
	}

	@Test
	@DisplayName("AC-RP-I7 UNAVAILABLE 은 조정 없음(예외 없음): 단독이면 입력과 equals, 다른 코드와 섞이면 그 코드만 적용된다")
	void unavailableIsIgnored() {
		PlanInputDto base = base(WalkLevel.NORMAL, difficultyPool());

		PlanInputDto alone = ReplanIntentResolver.resolve(codes(ReplanReason.UNAVAILABLE), base);
		PlanInputDto mixed = ReplanIntentResolver.resolve(codes(ReplanReason.UNAVAILABLE, ReplanReason.ADD_REST),
				base);

		assertThat(alone).isEqualTo(base);
		assertThat(mixed).isEqualTo(ReplanIntentResolver.resolve(codes(ReplanReason.ADD_REST), base));
	}
}
