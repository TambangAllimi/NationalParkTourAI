package com.npjourney.pipeline.engine;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.RouteResultDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;

/**
 * 이동시간 행렬에서 구간을 조회한다. 구간이 없으면 좌표 없는 라벨로 IllegalStateException.
 */
final class LegLookup {

    /** 출발지·귀가지는 사용자 위치일 수 있으므로 좌표 대신 이 라벨을 쓴다. */
    static final String ORIGIN_LABEL = "출발지";
    static final String RETURN_LABEL = "귀가지";

    private LegLookup() {
    }

    static RouteResultDto require(
            TravelTimeMatrix matrix, GeoPointDto from, GeoPointDto to, String fromLabel, String toLabel) {
        return matrix.get(from, to).orElseThrow(() ->
                new IllegalStateException("TravelTimeMatrix 구간 누락: " + fromLabel + " -> " + toLabel));
    }

    /** 장소 라벨 {placeType}:{placeRefId}. */
    static String labelOf(PlaceCandidateDto candidate) {
        return candidate.placeType() + ":" + candidate.placeRefId();
    }
}
