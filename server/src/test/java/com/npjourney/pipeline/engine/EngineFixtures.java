package com.npjourney.pipeline.engine;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.RouteResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.dto.TravelTimeMatrix.Leg;
import com.npjourney.pipeline.fake.FakeRatingWeightProvider;
import com.npjourney.pipeline.port.RatingWeightProvider;
import java.time.OffsetDateTime;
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

	// ---- 결과 읽기 ----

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
