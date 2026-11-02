package com.npjourney.pipeline.search;

import com.npjourney.common.dto.GeoPointDto;

/** 기준 좌표 ±{@link CandidateScorer#RADIUS_DEGREES} 의 위경도 사각형(경계 포함). */
record BoundingBox(double minLat, double maxLat, double minLng, double maxLng) {

    static BoundingBox around(GeoPointDto center) {
        double radius = CandidateScorer.RADIUS_DEGREES;
        return new BoundingBox(center.lat() - radius, center.lat() + radius,
                center.lng() - radius, center.lng() + radius);
    }
}
