package com.npjourney.pipeline.route;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.TransportType;
import com.npjourney.pipeline.dto.RouteResultDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

/**
 * 추정 공식(AC-PT-T1~T5). 기대값은 Handoff 공식으로 손계산한다. 경계 사례는 도로 거리가 구간 안쪽에 확실히 들어오고
 * ceil 결과가 정수 경계에서 떨어지도록 좌표를 만든다(같은 경도에서 위도만 옮기면 Haversine = R × Δφ).
 */
@DisplayName("TravelTimeEstimator 추정 공식")
class TravelTimeEstimatorTest {

	private static final double EARTH_RADIUS_M = 6_371_000.0;
	/** 반지름 상수 차이(6371.0km vs 6371.0088km)와 반올림을 흡수하는 도로 거리 허용 오차. */
	private static final int DISTANCE_TOLERANCE_M = 5;
	private static final GeoPointDto BASE = new GeoPointDto(35.0, 127.0);
	private static final GeoPointDto JEONJU = new GeoPointDto(35.8468, 127.1294);
	private static final GeoPointDto DEOGYU_ANCHOR = new GeoPointDto(35.8640, 127.7420);

	/** BASE 에서 정북으로, 도로 추정 거리(직선 × 1.3)가 roadM 이 되는 점. */
	private static GeoPointDto northByRoad(double roadM) {
		double straightM = roadM / TravelTimeEstimator.DETOUR_FACTOR;
		return new GeoPointDto(BASE.lat() + Math.toDegrees(straightM / EARTH_RADIUS_M), BASE.lng());
	}

	@ParameterizedTest
	@EnumSource(TransportType.class)
	@DisplayName("AC-PT-T1 같은 좌표 → 0분·0m, estimated=true (대중교통도 대기 없음)")
	void samePointIsZero(TransportType transport) {
		RouteResultDto result = TravelTimeEstimator.estimate(BASE, new GeoPointDto(BASE.lat(), BASE.lng()), transport);

		assertThat(result).isEqualTo(new RouteResultDto(0, 0, true));
	}

	/*
	 * 도로km → 자차 기대(분):
	 *   3.9  ≤5   30km/h →  7.80 →  8
	 *   4.9  ≤5   30km/h →  9.80 → 10   (5km 경계 안쪽)
	 *   5.2  ≤20  50km/h →  6.24 →  7   (30km/h 였다면 11)
	 *  19.9  ≤20  50km/h → 23.88 → 24   (20km 경계 안쪽)
	 *  20.5  >20  70km/h → 17.57 → 18   (50km/h 였다면 25)
	 *  78.0  >20  70km/h → 66.86 → 67   (Handoff 예: 직선 60km)
	 */
	@ParameterizedTest(name = "도로 {0}m → {1}km/h → {2}분")
	@CsvSource({
			"3900, 30, 8",
			"4900, 30, 10",
			"5200, 50, 7",
			"19900, 50, 24",
			"20500, 70, 18",
			"78000, 70, 67"})
	@DisplayName("AC-PT-T2 자차는 도로 거리 구간별 평균속도(≤5km 30, ≤20km 50, 초과 70km/h)")
	void privateCarUsesBandSpeed(int roadM, double speedKmh, int expectedMin) {
		RouteResultDto result = TravelTimeEstimator.estimate(BASE, northByRoad(roadM), TransportType.PRIVATE_CAR);

		assertThat(result.distanceM()).isCloseTo(roadM, within(DISTANCE_TOLERANCE_M));
		assertThat(result.durationMin()).isEqualTo(expectedMin)
				.isEqualTo((int) Math.ceil(roadM / 1000.0 / speedKmh * 60));
		assertThat(result.estimated()).isTrue();
	}

	@Test
	@DisplayName("AC-PT-T2 구간 속도 상수는 30·50·70km/h, 경계는 5·20km 이다")
	void bandConstants() {
		assertThat(TravelTimeEstimator.SHORT_ROAD_KM).isEqualTo(5.0);
		assertThat(TravelTimeEstimator.MID_ROAD_KM).isEqualTo(20.0);
		assertThat(TravelTimeEstimator.SHORT_CAR_SPEED_KMH).isEqualTo(30.0);
		assertThat(TravelTimeEstimator.MID_CAR_SPEED_KMH).isEqualTo(50.0);
		assertThat(TravelTimeEstimator.LONG_CAR_SPEED_KMH).isEqualTo(70.0);
		assertThat(TravelTimeEstimator.DETOUR_FACTOR).isEqualTo(1.3);
	}

	/*
	 * 도로km → 대중교통 기대(분) = ceil(km/20×60) + 10:
	 *   3.9 → 11.7 → 12 + 10 = 22
	 *  19.9 → 59.7 → 60 + 10 = 70
	 *  30.5 → 91.5 → 92 + 10 = 102
	 */
	@ParameterizedTest(name = "도로 {0}m → {1}분")
	@CsvSource({"3900, 22", "19900, 70", "30500, 102"})
	@DisplayName("AC-PT-T3 대중교통 = ceil(도로km/20×60) + 10")
	void publicTransportAddsWait(int roadM, int expectedMin) {
		RouteResultDto result = TravelTimeEstimator.estimate(BASE, northByRoad(roadM), TransportType.PUBLIC_TRANSPORT);

		assertThat(result.distanceM()).isCloseTo(roadM, within(DISTANCE_TOLERANCE_M));
		assertThat(result.durationMin()).isEqualTo(expectedMin);
		assertThat(result.estimated()).isTrue();
	}

	@Test
	@DisplayName("AC-PT-T4 전주 ↔ 덕유산: 직선 55~65km, distanceM = round(직선 × 1.3), 자차 70km/h 구간")
	void knownPairWithinRange() {
		RouteResultDto result = TravelTimeEstimator.estimate(JEONJU, DEOGYU_ANCHOR, TransportType.PRIVATE_CAR);

		// 손계산: 직선 ≈ 55,243m → 도로 ≈ 71,815m → 71.815/70×60 = 61.56 → 62분
		assertThat(result.distanceM() / TravelTimeEstimator.DETOUR_FACTOR).isBetween(55_000.0, 65_000.0);
		assertThat(result.distanceM()).isCloseTo(71_815, within(DISTANCE_TOLERANCE_M));
		assertThat(result.durationMin()).isBetween(55, 75).isEqualTo(62);
		assertThat(result.estimated()).isTrue();
	}

	@ParameterizedTest
	@EnumSource(TransportType.class)
	@DisplayName("AC-PT-T5 방향 대칭: A→B = B→A")
	void symmetric(TransportType transport) {
		assertThat(TravelTimeEstimator.estimate(JEONJU, DEOGYU_ANCHOR, transport))
				.isEqualTo(TravelTimeEstimator.estimate(DEOGYU_ANCHOR, JEONJU, transport));
		assertThat(TravelTimeEstimator.estimate(BASE, northByRoad(4900), transport))
				.isEqualTo(TravelTimeEstimator.estimate(northByRoad(4900), BASE, transport));
	}
}
