package com.npjourney.pipeline.fake;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.TransportType;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.RouteResultDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.dto.TravelTimeMatrix.Leg;
import com.npjourney.pipeline.port.TravelTimeService;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** Haversine 거리와 고정 평균속도로 모든 구간을 근사하는 Fake. 모든 구간이 estimated=true 다. */
@Profile("fake")
@Component
public class FakeTravelTimeService implements TravelTimeService {

    // Fake 전용 평균속도다. 엔진 정책 값이 아니다.
    private static final double PRIVATE_CAR_SPEED_KMH = 40.0;
    private static final double PUBLIC_TRANSPORT_SPEED_KMH = 20.0;
    private static final double EARTH_RADIUS_M = 6_371_000.0;
    private static final double METERS_PER_KM = 1000.0;
    private static final double MINUTES_PER_HOUR = 60.0;

    @Override
    public TravelTimeMatrix buildMatrix(
            GeoPointDto origin, List<PlaceCandidateDto> candidates, TransportType transport) {
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(candidates, "candidates");
        Objects.requireNonNull(transport, "transport");
        if (candidates.isEmpty()) {
            return TravelTimeMatrix.empty();
        }
        double speedKmh = speedOf(transport);
        Map<Leg, RouteResultDto> legs = new HashMap<>();
        for (PlaceCandidateDto from : candidates) {
            putLeg(legs, origin, from.point(), speedKmh);
            putLeg(legs, from.point(), origin, speedKmh);
            for (PlaceCandidateDto to : candidates) {
                if (from != to) {
                    putLeg(legs, from.point(), to.point(), speedKmh);
                }
            }
        }
        return new TravelTimeMatrix(legs);
    }

    private static double speedOf(TransportType transport) {
        return switch (transport) {
            case PRIVATE_CAR -> PRIVATE_CAR_SPEED_KMH;
            case PUBLIC_TRANSPORT -> PUBLIC_TRANSPORT_SPEED_KMH;
        };
    }

    private static void putLeg(Map<Leg, RouteResultDto> legs, GeoPointDto from, GeoPointDto to, double speedKmh) {
        int distanceM = (int) Math.round(haversineMeters(from, to));
        int durationMin = (int) Math.ceil(distanceM / METERS_PER_KM / speedKmh * MINUTES_PER_HOUR);
        legs.put(new Leg(from, to), new RouteResultDto(durationMin, distanceM, true));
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
