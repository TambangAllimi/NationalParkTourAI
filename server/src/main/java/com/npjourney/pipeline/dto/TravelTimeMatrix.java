package com.npjourney.pipeline.dto;

import com.npjourney.common.dto.GeoPointDto;
import java.util.Map;
import java.util.Optional;

/**
 * Step C 결과: 좌표(GeoPointDto 값 동등)를 노드 키로 하는 구간별 이동 결과. 불변이다.
 */
public record TravelTimeMatrix(Map<Leg, RouteResultDto> legs) {

    /** 방향이 있는 구간(from → to). 둘 다 필수. */
    public record Leg(GeoPointDto from, GeoPointDto to) {
    }

    /** 구간이 0개인 행렬. */
    public static TravelTimeMatrix empty() {
        throw new UnsupportedOperationException("S4");
    }

    /** 새 인스턴스를 돌려준다(원본 불변). 같은 구간이 있으면 새 값으로 교체한다. */
    public TravelTimeMatrix with(GeoPointDto from, GeoPointDto to, RouteResultDto result) {
        throw new UnsupportedOperationException("S4");
    }

    /** 구간 조회. 없으면 Optional.empty(). */
    public Optional<RouteResultDto> get(GeoPointDto from, GeoPointDto to) {
        throw new UnsupportedOperationException("S4");
    }

    /** 구간 수. */
    public int size() {
        throw new UnsupportedOperationException("S4");
    }
}
