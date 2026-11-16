package com.npjourney.pipeline.dto;

import com.npjourney.common.dto.GeoPointDto;
import java.util.HashMap;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

/**
 * Step C 결과: 좌표(GeoPointDto 값 동등)를 노드 키로 하는 구간별 이동 결과. 불변이다.
 */
public record TravelTimeMatrix(Map<Leg, RouteResultDto> legs) {

    public TravelTimeMatrix {
        legs = Map.copyOf(Objects.requireNonNull(legs, "legs"));
    }

    /** 방향이 있는 구간(from → to). 둘 다 필수. */
    public record Leg(GeoPointDto from, GeoPointDto to) {

        public Leg {
            Objects.requireNonNull(from, "from");
            Objects.requireNonNull(to, "to");
        }
    }

    /** 구간이 0개인 행렬. */
    public static TravelTimeMatrix empty() {
        return new TravelTimeMatrix(Map.of());
    }

    /** 새 인스턴스를 돌려준다(원본 불변). 같은 구간이 있으면 새 값으로 교체한다. */
    public TravelTimeMatrix with(GeoPointDto from, GeoPointDto to, RouteResultDto result) {
        Objects.requireNonNull(result, "result");
        Map<Leg, RouteResultDto> merged = new HashMap<>(legs);
        merged.put(new Leg(from, to), result);
        return new TravelTimeMatrix(merged);
    }

    /** 구간 조회. 없으면 Optional.empty(). */
    public Optional<RouteResultDto> get(GeoPointDto from, GeoPointDto to) {
        return Optional.ofNullable(legs.get(new Leg(from, to)));
    }

    /** 구간 수. */
    public int size() {
        return legs.size();
    }
}
