package com.npjourney.pipeline.route;

import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.RouteResultDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.dto.TravelTimeMatrix.Leg;
import com.npjourney.pipeline.port.TravelTimeService;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * TravelTimeService 실구현(Step C). 모든 구간을 {@link TravelTimeEstimator} 로 추정하되, 자차이면 오차가 가장 큰
 * 출발지 구간만 실제 길찾기({@link DrivingRoute}) 1회로 보정한다. 도착점은 산속 코스 대신 후보 중심에 가장 가까운
 * 도로 위 장소(LOCAL_POI)이고, (실제 ÷ 추정) 비율을 출발지↔각 후보 구간에 곱한다. 장소 사이 구간은 추정 그대로다.
 * 길찾기가 없거나 실패하면 모든 구간이 추정이다.
 */
@Component
@Profile("!fake")
public class EstimatedTravelTimeService implements TravelTimeService {

    static final double MIN_RATIO = 0.5;
    static final double MAX_RATIO = 3.0;

    private final DrivingRoute drivingRoute;

    public EstimatedTravelTimeService(DrivingRoute drivingRoute) {
        this.drivingRoute = drivingRoute;
    }

    /** 출발지 구간 보정값. anchor 구간은 실제 값으로, 나머지 출발지 구간은 비율로 고친다. */
    private record Calibration(GeoPointDto anchor, RouteResultDto actual, double durationRatio,
            double distanceRatio) {

        static final Calibration NONE = new Calibration(null, null, 1.0, 1.0);

        RouteResultDto apply(GeoPointDto from, GeoPointDto to, RouteResultDto estimate) {
            if (this == NONE) {
                return estimate;
            }
            if (to.equals(anchor)) {
                return actual;
            }
            return new RouteResultDto((int) Math.ceil(estimate.durationMin() * durationRatio),
                    (int) Math.round(estimate.distanceM() * distanceRatio), true);
        }
    }

    @Override
    public TravelTimeMatrix buildMatrix(GeoPointDto origin, List<PlaceCandidateDto> candidates, TransportType transport) {
        Objects.requireNonNull(origin, "origin");
        Objects.requireNonNull(candidates, "candidates");
        Objects.requireNonNull(transport, "transport");
        if (candidates.isEmpty()) {
            return TravelTimeMatrix.empty();
        }
        Calibration calibration = calibrate(origin, candidates, transport);
        Map<Leg, RouteResultDto> legs = new HashMap<>();
        for (PlaceCandidateDto from : candidates) {
            putOriginLeg(legs, origin, from.point(), transport, calibration);
            putOriginLeg(legs, from.point(), origin, transport, calibration);
            for (PlaceCandidateDto to : candidates) {
                if (from != to) {
                    legs.put(new Leg(from.point(), to.point()),
                            TravelTimeEstimator.estimate(from.point(), to.point(), transport));
                }
            }
        }
        return new TravelTimeMatrix(legs);
    }

    private static void putOriginLeg(Map<Leg, RouteResultDto> legs, GeoPointDto from, GeoPointDto to,
            TransportType transport, Calibration calibration) {
        legs.put(new Leg(from, to), calibration.apply(from, to, TravelTimeEstimator.estimate(from, to, transport)));
    }

    private Calibration calibrate(GeoPointDto origin, List<PlaceCandidateDto> candidates, TransportType transport) {
        if (transport != TransportType.PRIVATE_CAR) {
            return Calibration.NONE;
        }
        Optional<GeoPointDto> anchor = roadAnchor(candidates);
        if (anchor.isEmpty()) {
            return Calibration.NONE;
        }
        RouteResultDto estimate = TravelTimeEstimator.estimate(origin, anchor.get(), transport);
        if (estimate.durationMin() <= 0 || estimate.distanceM() <= 0) {
            return Calibration.NONE;
        }
        return drivingRoute.drive(origin, anchor.get())
                .map(actual -> new Calibration(anchor.get(), actual,
                        clamp((double) actual.durationMin() / estimate.durationMin()),
                        clamp((double) actual.distanceM() / estimate.distanceM())))
                .orElse(Calibration.NONE);
    }

    /** 후보 중심(위·경도 평균)에 가장 가까운 LOCAL_POI. 코스는 입구가 산속일 수 있어 제외한다. */
    private static Optional<GeoPointDto> roadAnchor(List<PlaceCandidateDto> candidates) {
        double centerLat = candidates.stream().mapToDouble(c -> c.point().lat()).average().orElseThrow();
        double centerLng = candidates.stream().mapToDouble(c -> c.point().lng()).average().orElseThrow();
        GeoPointDto center = new GeoPointDto(centerLat, centerLng);
        return candidates.stream()
                .filter(candidate -> candidate.placeType() == PlaceType.LOCAL_POI)
                .map(PlaceCandidateDto::point)
                .min(Comparator.comparingDouble(
                        point -> TravelTimeEstimator.estimate(center, point, TransportType.PRIVATE_CAR).distanceM()));
    }

    private static double clamp(double ratio) {
        return Math.max(MIN_RATIO, Math.min(MAX_RATIO, ratio));
    }
}
