package com.npjourney.pipeline.route;

import com.npjourney.common.enums.TransportType;
import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.pipeline.dto.RouteResultDto;
import java.util.Objects;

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
    private static final double EARTH_RADIUS_M = 6_371_000.0;
    private static final double METERS_PER_KM = 1000.0;
    private static final double MINUTES_PER_HOUR = 60.0;

    private TravelTimeEstimator() {
    }

    public static RouteResultDto estimate(GeoPointDto from, GeoPointDto to, TransportType transport) {
        Objects.requireNonNull(from, "from");
        Objects.requireNonNull(to, "to");
        Objects.requireNonNull(transport, "transport");
        int roadM = (int) Math.round(haversineMeters(from, to) * DETOUR_FACTOR);
        if (roadM == 0) {
            return new RouteResultDto(0, 0, true);
        }
        double roadKm = roadM / METERS_PER_KM;
        int durationMin = switch (transport) {
            case PRIVATE_CAR -> minutesAt(roadKm, carSpeedKmh(roadKm));
            case PUBLIC_TRANSPORT -> minutesAt(roadKm, TRANSIT_SPEED_KMH) + TRANSIT_WAIT_MIN;
        };
        return new RouteResultDto(durationMin, roadM, true);
    }

    private static double carSpeedKmh(double roadKm) {
        if (roadKm <= SHORT_ROAD_KM) {
            return SHORT_CAR_SPEED_KMH;
        }
        if (roadKm <= MID_ROAD_KM) {
            return MID_CAR_SPEED_KMH;
        }
        return LONG_CAR_SPEED_KMH;
    }

    private static int minutesAt(double roadKm, double speedKmh) {
        return (int) Math.ceil(roadKm / speedKmh * MINUTES_PER_HOUR);
    }

    private static double haversineMeters(GeoPointDto from, GeoPointDto to) {
        double lat1 = Math.toRadians(from.lat());
        double lat2 = Math.toRadians(to.lat());
        double deltaLat = lat2 - lat1;
        double deltaLng = Math.toRadians(to.lng() - from.lng());
        double a = Math.pow(Math.sin(deltaLat / 2), 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.pow(Math.sin(deltaLng / 2), 2);
        return 2 * EARTH_RADIUS_M * Math.asin(Math.sqrt(a));
    }
}
