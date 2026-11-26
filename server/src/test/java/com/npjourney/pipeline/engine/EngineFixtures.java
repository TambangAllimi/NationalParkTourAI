package com.npjourney.pipeline.engine;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.RouteResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.dto.TravelTimeMatrix.Leg;
import com.npjourney.pipeline.engine.EngineRuleProperties.MealWindow;
import com.npjourney.pipeline.engine.EngineRuleProperties.StaminaLimit;
import com.npjourney.pipeline.fake.FakeRatingWeightProvider;
import com.npjourney.pipeline.port.RatingWeightProvider;
import java.time.OffsetDateTime;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * engine-1 Handoff 6.0 공통 픽스처. 모든 팩토리는 호출마다 새 인스턴스를 만든다(AC-R1 의 "새로 만든 같은 값" 검증용).
 * 후보 좌표는 id 마다 다르고 출발지와도 다르다. placeRefId 는 픽스처 전체에서 겹치지 않는다.
 */
final class EngineFixtures {

	static final GeoPointDto O = new GeoPointDto(35.0, 127.0);
	static final OffsetDateTime START = OffsetDateTime.parse("2026-10-10T09:00:00+09:00");
	static final OffsetDateTime END = at("18:00");
	static final OffsetDateTime END_LATE = at("23:59");
	static final int UNIFORM_MIN = 10;

	static final long T1_ID = 1L;
	static final long T2_ID = 2L;
	static final long F1_ID = 11L;
	static final long F2_ID = 12L;
	static final long F3_ID = 13L;
	static final long F4_ID = 14L;
	static final long S1_ID = 21L;
	static final long S2_ID = 22L;
	static final long S3_ID = 23L;
	static final long S4_ID = 24L;
	static final long E1_ID = 31L;
	static final long C1_ID = 41L;
	static final long L1_ID = 51L;

	private static final int METERS_PER_MINUTE = 1000;

	private EngineFixtures() {
	}

	/** 2026-10-10 의 HH:mm(+09:00). */
	static OffsetDateTime at(String hhmm) {
		return OffsetDateTime.parse("2026-10-10T" + hhmm + ":00+09:00");
	}

	static GeoPointDto pointOf(long id) {
		return new GeoPointDto(35.0 + 0.01 * id, 127.0 + 0.01 * id);
	}

	// ---- 후보 ----

	static PlaceCandidateDto trail(long id, double score, Integer durationMin) {
		return new PlaceCandidateDto(PlaceType.PARK_COURSE, id, "코스" + id, PlaceCategory.TRAIL, pointOf(id),
				DataSource.PLAN_A_OFFICIAL, "https://example.test/course/" + id, null, null, durationMin, null, score);
	}

	static PlaceCandidateDto poi(long id, PlaceCategory category, double score, Integer stayMin) {
		return new PlaceCandidateDto(PlaceType.LOCAL_POI, id, "장소" + id, category, pointOf(id),
				null, null, stayMin, null, null, null, score);
	}

	/** T1 = PARK_COURSE 1, TRAIL, stayMin=null, durationMin=90, score 0.9. */
	static PlaceCandidateDto t1() {
		return trail(T1_ID, 0.9, 90);
	}

	static PlaceCandidateDto t1(double score) {
		return trail(T1_ID, score, 90);
	}

	/** T2 = PARK_COURSE 2, TRAIL, durationMin=60. */
	static PlaceCandidateDto t2(double score) {
		return trail(T2_ID, score, 60);
	}

	/** FOOD 후보(stayMin 60). */
	static PlaceCandidateDto food(long id, double score) {
		return poi(id, PlaceCategory.FOOD, score, 60);
	}

	/** F1 = LOCAL_POI 11, FOOD, stayMin=60, score 0.8. */
	static PlaceCandidateDto f1() {
		return food(F1_ID, 0.8);
	}

	/** SIGHTSEEING 후보(stayMin=null → 기본 60). */
	static PlaceCandidateDto sightseeing(long id, double score) {
		return poi(id, PlaceCategory.SIGHTSEEING, score, null);
	}

	/** S1 = LOCAL_POI 21, SIGHTSEEING, stayMin=null, score 0.7. */
	static PlaceCandidateDto s1() {
		return sightseeing(S1_ID, 0.7);
	}

	static PlaceCandidateDto e1() {
		return poi(E1_ID, PlaceCategory.EXPERIENCE, 0.6, null);
	}

	static PlaceCandidateDto c1() {
		return poi(C1_ID, PlaceCategory.COMMERCIAL, 0.5, null);
	}

	static PlaceCandidateDto l1() {
		return poi(L1_ID, PlaceCategory.LODGING, 0.4, null);
	}

	// ---- 입력 ----

	static PlanInputDto input(List<PlaceCandidateDto> candidates, OffsetDateTime end) {
		return input(candidates, START, end);
	}

	static PlanInputDto input(List<PlaceCandidateDto> candidates, OffsetDateTime start, OffsetDateTime end) {
		return new PlanInputDto(candidates, O, start, end, null, null,
				TransportType.PRIVATE_CAR, WalkLevel.NORMAL, null, null, null);
	}

	// ---- 행렬 ----

	static RouteResultDto route(int minutes, boolean estimated) {
		return new RouteResultDto(minutes, minutes * METERS_PER_MINUTE, estimated);
	}

	/** origin→c, c→origin, ci→cj(i≠j) 를 모두 같은 값으로 채운 완전 행렬. */
	static TravelTimeMatrix uniformMatrix(
			GeoPointDto origin, List<PlaceCandidateDto> candidates, int minutes, boolean estimated) {
		Map<Leg, RouteResultDto> legs = new LinkedHashMap<>();
		for (PlaceCandidateDto from : candidates) {
			legs.put(new Leg(origin, from.point()), route(minutes, estimated));
			legs.put(new Leg(from.point(), origin), route(minutes, estimated));
			for (PlaceCandidateDto to : candidates) {
				if (!from.point().equals(to.point())) {
					legs.put(new Leg(from.point(), to.point()), route(minutes, estimated));
				}
			}
		}
		return new TravelTimeMatrix(legs);
	}

	/** uniform 10분, estimated=false. */
	static TravelTimeMatrix uniformMatrix(List<PlaceCandidateDto> candidates) {
		return uniformMatrix(O, candidates, UNIFORM_MIN, false);
	}

	/** 구간 하나를 분 값으로 덮어쓴다(estimated=false). */
	static TravelTimeMatrix withLeg(TravelTimeMatrix matrix, GeoPointDto from, GeoPointDto to, int minutes) {
		return matrix.with(from, to, route(minutes, false));
	}

	/** 구간 하나를 뺀 새 행렬. */
	static TravelTimeMatrix without(TravelTimeMatrix matrix, GeoPointDto from, GeoPointDto to) {
		Map<Leg, RouteResultDto> legs = new LinkedHashMap<>(matrix.legs());
		legs.remove(new Leg(from, to));
		return new TravelTimeMatrix(legs);
	}

	// ---- 기준 시나리오 B0 ----

	/** 입력 순서 [S1, F1, T1]. */
	static List<PlaceCandidateDto> b0Candidates() {
		return List.of(s1(), f1(), t1());
	}

	static TravelTimeMatrix b0Matrix() {
		return uniformMatrix(b0Candidates());
	}

	static PlanInputDto b0Input(OffsetDateTime end) {
		return input(b0Candidates(), end);
	}

	// ---- 엔진 ----

	static JourneyEngine engine() {
		return engine(new FakeRatingWeightProvider());
	}

	static JourneyEngine engine(RatingWeightProvider weights) {
		return new JourneyEngine(weights, new StayTimePolicy(StayTimeProperties.defaults()));
	}

	// ---- engine-2 후보 (Handoff 6.0 추가분) ----

	/** T60 = PARK_COURSE 1, TRAIL, durationMin 60, score 0.9. */
	static PlaceCandidateDto t60() {
		return trail(T1_ID, 0.9, 60);
	}

	/** S2x = LOCAL_POI 22, SIGHTSEEING, stayMin 10(하한 30 미만), score 0.6. */
	static PlaceCandidateDto s2x() {
		return poi(S2_ID, PlaceCategory.SIGHTSEEING, 0.6, 10);
	}

	/** F2 = LOCAL_POI 12, FOOD, stayMin 60, score 0.7. */
	static PlaceCandidateDto f2() {
		return food(F2_ID, 0.7);
	}

	/** F3 = LOCAL_POI 13, FOOD, stayMin 60, score 0.6. */
	static PlaceCandidateDto f3() {
		return food(F3_ID, 0.6);
	}

	// ---- engine-2 입력·엔진 ----

	static PlanInputDto inputWith(List<PlaceCandidateDto> candidates, OffsetDateTime start, OffsetDateTime end,
			StaminaLevel staminaLevel, Integer restMin) {
		return new PlanInputDto(candidates, O, start, end, null, restMin,
				TransportType.PRIVATE_CAR, WalkLevel.NORMAL, staminaLevel, null, null);
	}

	/** START 09:00 기준. */
	static PlanInputDto inputWith(List<PlaceCandidateDto> candidates, OffsetDateTime end,
			StaminaLevel staminaLevel, Integer restMin) {
		return inputWith(candidates, START, end, staminaLevel, restMin);
	}

	static JourneyEngine engine(EngineRuleProperties rules) {
		return engine(new FakeRatingWeightProvider(), rules);
	}

	static JourneyEngine engine(RatingWeightProvider weights, EngineRuleProperties rules) {
		return new JourneyEngine(weights, new StayTimePolicy(StayTimeProperties.defaults()), rules);
	}

	/** 한 체력 단계의 상한만 바꾸고 나머지는 기본값인 설정. */
	static EngineRuleProperties rulesWithLimit(StaminaLevel level, int maxLegTravelMin, int maxTourMin) {
		return new EngineRuleProperties(Map.of(level, new StaminaLimit(maxLegTravelMin, maxTourMin)), null);
	}

	static EngineRuleProperties rulesWithWindows(List<MealWindow> windows) {
		return new EngineRuleProperties(null, windows);
	}

	// ---- engine-2 공용 Given ----

	/** AC-ST1 Given: 입력 순서 [L1, C1, E1, S1, F1, T90]. 기본 체류 [90,60,60,90,40,0], 방문 간 이동 합 50. */
	static List<PlaceCandidateDto> staminaCandidates() {
		return List.of(l1(), c1(), e1(), s1(), f1(), t1());
	}

	/** AC-ST3 Given: [T90, F1, S1, S2x]. */
	static List<PlaceCandidateDto> replacementCandidates() {
		return List.of(t1(), f1(), s1(), s2x());
	}

	/** AC-ME2 Given: [S1, F2, E1, F1, T60]. 기본 선택 [T1, F1, S1, E1], 쓰지 않은 FOOD [F2]. */
	static List<PlaceCandidateDto> mealCandidates() {
		return List.of(s1(), f2(), e1(), f1(), t60());
	}

	/** AC-ME7 Given: [C1, E1, S1, F3, F2, F1, T60]. */
	static List<PlaceCandidateDto> dinnerCandidates() {
		return List.of(c1(), e1(), s1(), f3(), f2(), f1(), t60());
	}

	/** AC-PR4 Given: [S1, F1, T90, S2(SIGHTSEEING 22, 0.6)]. */
	static List<PlaceCandidateDto> deadlineReplacementCandidates() {
		return List.of(s1(), f1(), t1(), sightseeing(S2_ID, 0.6));
	}

	/** AC-PR4 행렬: uniform 10 + S1→O=40, S2→O=2, F1→S2=32. */
	static TravelTimeMatrix deadlineReplacementMatrix(List<PlaceCandidateDto> candidates) {
		PlaceCandidateDto replacement = candidates.get(3);
		TravelTimeMatrix matrix = uniformMatrix(candidates);
		matrix = withLeg(matrix, candidates.get(0).point(), O, 40);
		matrix = withLeg(matrix, replacement.point(), O, 2);
		return withLeg(matrix, candidates.get(1).point(), replacement.point(), 32);
	}

	/** AC-ST1 의 체류 축소 결과(LIGHT). */
	static final List<String> ST1_REDUCED = List.of(
			"1 09:10~10:40", "11 10:50~11:40", "21 11:50~12:20", "31 12:30~13:30", "41 13:40~14:00", "51 14:10~14:10");

	/** AC-ST2 의 축소 없는 결과(engine-1 AC-S1 값). */
	static final List<String> ST1_FULL = List.of(
			"1 09:10~10:40", "11 10:50~11:50", "21 12:00~13:00", "31 13:10~14:40", "41 14:50~15:30", "51 15:40~15:40");

	/** AC-ME4 의 식사 삽입 없는 결과(AC-ME2 Given 의 기본 선택). */
	static final List<String> ME2_BASE = List.of(
			"1 09:10~10:10", "11 10:20~11:20", "21 11:30~12:30", "31 12:40~14:10");

	/** AC-ME2 의 점심 삽입 결과. */
	static final List<String> ME2_INSERTED = List.of(
			"1 09:10~10:10", "11 10:20~11:20", "12 11:30~12:30", "21 12:40~13:40", "31 13:50~15:20");

	/** engine-1 AC-T1 의 B0 표. */
	static final List<String> B0_SCHEDULE = List.of("1 09:10~10:40", "11 10:50~11:50", "21 12:00~13:00");

	// ---- 결과 읽기 ----

	private static final DateTimeFormatter WALL_CLOCK = DateTimeFormatter.ofPattern("HH:mm");

	/** 시각의 오프셋 벽시계 HH:mm. */
	static String hhmm(OffsetDateTime time) {
		return time.format(WALL_CLOCK);
	}

	/** 슬롯마다 "{placeRefId} {arrival}~{departure}" (벽시계 HH:mm). */
	static List<String> schedule(TimelineDto timeline) {
		return timeline.slots().stream()
				.map(slot -> slot.placeRefId() + " " + hhmm(slot.arrival()) + "~" + hhmm(slot.departure()))
				.toList();
	}

	static List<Integer> stays(TimelineDto timeline) {
		return timeline.slots().stream().map(TimelineSlotDto::stayMin).toList();
	}

	/** 슬롯별 travelToNextMin(마지막은 null). */
	static List<Integer> travelsToNext(TimelineDto timeline) {
		return timeline.slots().stream().map(TimelineSlotDto::travelToNextMin).toList();
	}

	/** 탐방 시간(Handoff 1장): 체류 합 + 방문 간 이동 합(null 제외). 휴식·출발·귀가 구간은 넣지 않는다. */
	static int tourMinutes(TimelineDto timeline) {
		return timeline.slots().stream()
				.mapToInt(slot -> slot.stayMin() + (slot.travelToNextMin() == null ? 0 : slot.travelToNextMin()))
				.sum();
	}

	static List<Boolean> travelEstimates(TimelineDto timeline) {
		return timeline.slots().stream().map(TimelineSlotDto::travelEstimated).toList();
	}

	static List<Long> refIds(TimelineDto timeline) {
		return timeline.slots().stream().map(TimelineSlotDto::placeRefId).toList();
	}

	static List<PlaceCategory> categories(TimelineDto timeline) {
		return timeline.slots().stream().map(TimelineSlotDto::category).toList();
	}

	static List<Long> refIdsOf(TimelineDto timeline, PlaceCategory category) {
		return timeline.slots().stream()
				.filter(slot -> slot.category() == category)
				.map(TimelineSlotDto::placeRefId)
				.toList();
	}

	static TimelineSlotDto lastSlot(TimelineDto timeline) {
		return timeline.slots().get(timeline.slots().size() - 1);
	}

	/**
	 * placeRefId → 가중치 맵 기반 스텁(없으면 1.0). 호출을 순서대로 기록한다.
	 */
	static final class RecordingWeights implements RatingWeightProvider {

		private static final double NEUTRAL = 1.0;

		private final Map<Long, Double> weightsByRefId;
		private final List<String> calls = Collections.synchronizedList(new ArrayList<>());

		RecordingWeights(Map<Long, Double> weightsByRefId) {
			this.weightsByRefId = Map.copyOf(weightsByRefId);
		}

		static RecordingWeights neutral() {
			return new RecordingWeights(Map.of());
		}

		@Override
		public double weightOf(PlaceType placeType, Long placeRefId) {
			calls.add(placeType + ":" + placeRefId);
			return weightsByRefId.getOrDefault(placeRefId, NEUTRAL);
		}

		/** "PLACE_TYPE:refId" 형식의 호출 기록(호출 순서). */
		List<String> calls() {
			return List.copyOf(calls);
		}
	}
}
