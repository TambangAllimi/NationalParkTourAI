package com.npjourney.pipeline.route;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.TransportType;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.RouteResultDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("출발지 구간 길찾기 보정 — 일정당 1회 실제 경로로 출발지↔장소 구간만 보정")
class OriginRouteCalibrationTest {

	private static final GeoPointDto JEONJU = new GeoPointDto(35.8457, 127.1296);
	private static final GeoPointDto TRAIL = new GeoPointDto(35.8600, 127.7460);
	private static final GeoPointDto NEAR_CENTER_POI = new GeoPointDto(35.8900, 127.7320);
	private static final GeoPointDto FAR_POI = new GeoPointDto(35.9500, 127.7000);

	private static PlaceCandidateDto candidate(PlaceType type, long id, PlaceCategory category, GeoPointDto point) {
		return new PlaceCandidateDto(type, id, "장소" + id, category, point, null, null, null, null, null, null, 1.0);
	}

	private static final List<PlaceCandidateDto> CANDIDATES = List.of(
			candidate(PlaceType.PARK_COURSE, 1, PlaceCategory.TRAIL, TRAIL),
			candidate(PlaceType.LOCAL_POI, 2, PlaceCategory.FOOD, NEAR_CENTER_POI),
			candidate(PlaceType.LOCAL_POI, 3, PlaceCategory.SIGHTSEEING, FAR_POI));

	/** 호출을 기록하고 정해진 결과를 돌려주는 스텁. */
	private static final class RecordingRoute implements DrivingRoute {
		private final Optional<RouteResultDto> result;
		private final List<GeoPointDto[]> calls = new ArrayList<>();

		RecordingRoute(Optional<RouteResultDto> result) {
			this.result = result;
		}

		@Override
		public Optional<RouteResultDto> drive(GeoPointDto from, GeoPointDto to) {
			calls.add(new GeoPointDto[] {from, to});
			return result;
		}
	}

	private static RouteResultDto estimate(GeoPointDto from, GeoPointDto to) {
		return TravelTimeEstimator.estimate(from, to, TransportType.PRIVATE_CAR);
	}

	@Test
	@DisplayName("자차: 후보 중심에 가장 가까운 POI 로 1번만 호출하고(코스 제외), 그 구간은 실제 값(estimated=false)")
	void callsOnceToPoiNearestCentroid() {
		RecordingRoute route = new RecordingRoute(Optional.of(new RouteResultDto(87, 77_600, false)));

		TravelTimeMatrix matrix = new EstimatedTravelTimeService(route)
				.buildMatrix(JEONJU, CANDIDATES, TransportType.PRIVATE_CAR);

		assertThat(route.calls).hasSize(1);
		assertThat(route.calls.getFirst()).containsExactly(JEONJU, NEAR_CENTER_POI);
		assertThat(matrix.get(JEONJU, NEAR_CENTER_POI)).contains(new RouteResultDto(87, 77_600, false));
	}

	@Test
	@DisplayName("다른 출발지↔장소 구간은 (실제 ÷ 추정) 비율을 곱하고 추정으로 표시, 장소 사이 구간은 그대로")
	void scalesOtherOriginLegsOnly() {
		RouteResultDto anchorEstimate = estimate(JEONJU, NEAR_CENTER_POI);
		RecordingRoute route = new RecordingRoute(Optional.of(new RouteResultDto(87, 77_600, false)));
		double ratio = 87.0 / anchorEstimate.durationMin();
		double distanceRatio = 77_600.0 / anchorEstimate.distanceM();

		TravelTimeMatrix matrix = new EstimatedTravelTimeService(route)
				.buildMatrix(JEONJU, CANDIDATES, TransportType.PRIVATE_CAR);

		RouteResultDto toTrail = estimate(JEONJU, TRAIL);
		assertThat(matrix.get(JEONJU, TRAIL)).contains(new RouteResultDto(
				(int) Math.ceil(toTrail.durationMin() * ratio), (int) Math.round(toTrail.distanceM() * distanceRatio),
				true));
		RouteResultDto back = estimate(FAR_POI, JEONJU);
		assertThat(matrix.get(FAR_POI, JEONJU)).contains(new RouteResultDto(
				(int) Math.ceil(back.durationMin() * ratio), (int) Math.round(back.distanceM() * distanceRatio), true));
		assertThat(matrix.get(TRAIL, FAR_POI)).contains(estimate(TRAIL, FAR_POI));
		assertThat(matrix.size()).isEqualTo(2 * 3 + 3 * 2);
	}

	@Test
	@DisplayName("비율은 0.5~3.0 으로 제한한다")
	void clampsRatio() {
		RouteResultDto anchorEstimate = estimate(JEONJU, NEAR_CENTER_POI);
		RecordingRoute route = new RecordingRoute(Optional.of(new RouteResultDto(10_000, 77_600, false)));

		TravelTimeMatrix matrix = new EstimatedTravelTimeService(route)
				.buildMatrix(JEONJU, CANDIDATES, TransportType.PRIVATE_CAR);

		RouteResultDto toTrail = estimate(JEONJU, TRAIL);
		assertThat(matrix.get(JEONJU, TRAIL).orElseThrow().durationMin())
				.isEqualTo((int) Math.ceil(toTrail.durationMin() * EstimatedTravelTimeService.MAX_RATIO));
		assertThat(anchorEstimate.durationMin()).isPositive();
	}

	@Test
	@DisplayName("가장 가까운 POI 가 도로 밖(결과 없음)이면 다음으로 가까운 POI 로 다시 시도한다(최대 3곳)")
	void triesNextPoiWhenNearestHasNoRoad() {
		List<GeoPointDto[]> calls = new ArrayList<>();
		DrivingRoute firstFails = (from, to) -> {
			calls.add(new GeoPointDto[] {from, to});
			return to.equals(NEAR_CENTER_POI) ? Optional.empty() : Optional.of(new RouteResultDto(95, 80_000, false));
		};

		TravelTimeMatrix matrix = new EstimatedTravelTimeService(firstFails)
				.buildMatrix(JEONJU, CANDIDATES, TransportType.PRIVATE_CAR);

		assertThat(calls).extracting(call -> call[1]).containsExactly(NEAR_CENTER_POI, FAR_POI);
		assertThat(matrix.get(JEONJU, FAR_POI)).contains(new RouteResultDto(95, 80_000, false));
	}

	@Test
	@DisplayName("도로변일 가능성이 높은 식당·상권 POI 를 관광·체험 POI 보다 먼저 시도한다(중심에서 더 멀어도)")
	void prefersFoodAndCommercialPois() {
		GeoPointDto mountainView = new GeoPointDto(35.8890, 127.7330);
		GeoPointDto shop = new GeoPointDto(35.9100, 127.7100);
		List<PlaceCandidateDto> candidates = List.of(
				candidate(PlaceType.LOCAL_POI, 21, PlaceCategory.SIGHTSEEING, mountainView),
				candidate(PlaceType.LOCAL_POI, 22, PlaceCategory.COMMERCIAL, shop));
		RecordingRoute route = new RecordingRoute(Optional.of(new RouteResultDto(86, 77_000, false)));

		new EstimatedTravelTimeService(route).buildMatrix(JEONJU, candidates, TransportType.PRIVATE_CAR);

		assertThat(route.calls).singleElement().satisfies(call -> assertThat(call[1]).isEqualTo(shop));
	}

	@Test
	@DisplayName("POI 가 여럿이어도 시도는 최대 3곳까지다")
	void triesAtMostThreePois() {
		List<PlaceCandidateDto> manyPois = new ArrayList<>();
		for (int i = 0; i < 6; i++) {
			manyPois.add(candidate(PlaceType.LOCAL_POI, 10 + i, PlaceCategory.FOOD,
					new GeoPointDto(35.88 + i * 0.01, 127.73)));
		}
		RecordingRoute route = new RecordingRoute(Optional.empty());

		new EstimatedTravelTimeService(route).buildMatrix(JEONJU, manyPois, TransportType.PRIVATE_CAR);

		assertThat(route.calls).hasSize(EstimatedTravelTimeService.MAX_ANCHOR_TRIES);
	}

	@Test
	@DisplayName("길찾기 결과가 없으면 모든 구간이 기존 추정과 같다")
	void noRouteKeepsEstimates() {
		RecordingRoute route = new RecordingRoute(Optional.empty());

		TravelTimeMatrix matrix = new EstimatedTravelTimeService(route)
				.buildMatrix(JEONJU, CANDIDATES, TransportType.PRIVATE_CAR);

		assertThat(matrix.get(JEONJU, NEAR_CENTER_POI)).contains(estimate(JEONJU, NEAR_CENTER_POI));
		assertThat(matrix.get(TRAIL, JEONJU)).contains(estimate(TRAIL, JEONJU));
	}

	@Test
	@DisplayName("대중교통이거나 POI 후보가 없으면 길찾기를 부르지 않는다")
	void skipsForTransitOrNoPoi() {
		RecordingRoute route = new RecordingRoute(Optional.of(new RouteResultDto(87, 77_600, false)));
		EstimatedTravelTimeService service = new EstimatedTravelTimeService(route);

		service.buildMatrix(JEONJU, CANDIDATES, TransportType.PUBLIC_TRANSPORT);
		TravelTimeMatrix coursesOnly = service.buildMatrix(JEONJU, List.of(CANDIDATES.getFirst()),
				TransportType.PRIVATE_CAR);

		assertThat(route.calls).isEmpty();
		assertThat(coursesOnly.get(JEONJU, TRAIL)).contains(estimate(JEONJU, TRAIL));
	}
}
