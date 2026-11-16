package com.npjourney.pipeline.route;

import com.npjourney.common.enums.TransportType;
import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.pipeline.dto.RouteResultDto;

/**
 * 지도 API 없이 이동시간을 추정한다(순수 계산). 직선거리에 도로 우회 계수를 곱하고,
 * 자차는 거리 구간별 평균속도, 대중교통은 평균속도 + 대기·환승 시간을 쓴다. 결과는 항상 estimated=true 다.
 */
public final class TravelTimeEstimator {

    static final double DETOUR_FACTOR = 1.3;
    static final double SHORT_ROAD_KM = 5.0;
    static final double MID_ROAD_KM = 20.0;
    static final double SHORT_CAR_SPEED_KMH = 30.0;
    static final double MID_CAR_SPEED_KMH = 50.0;
    static final double LONG_CAR_SPEED_KMH = 70.0;
    static final double TRANSIT_SPEED_KMH = 20.0;
    static final int TRANSIT_WAIT_MIN = 10;

    private TravelTimeEstimator() {
    }

    public static RouteResultDto estimate(GeoPointDto from, GeoPointDto to, TransportType transport) {
        throw new UnsupportedOperationException("S4 에서 구현");
    }
}
