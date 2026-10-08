package com.npjourney.pipeline.engine;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.pipeline.dto.RouteResultDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;

/**
 * 이동시간 행렬에서 구간을 조회한다. 구간이 없으면 좌표 없는 라벨로 IllegalStateException.
 */
final class LegLookup {

    private LegLookup() {
    }

    static RouteResultDto require(
            TravelTimeMatrix matrix, GeoPointDto from, GeoPointDto to, String fromLabel, String toLabel) {
        throw new UnsupportedOperationException("S4");
    }
}
