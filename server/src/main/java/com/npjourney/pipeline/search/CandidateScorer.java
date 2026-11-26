package com.npjourney.pipeline.search;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.DataSource;
import java.util.Set;

/**
 * 후보 점수 계산. 출처 점수가 항상 우선하도록
 * {@code DISTANCE_WEIGHT + TAG_MATCH_BONUS * MAX_TAG_MATCHES < SOURCE_STEP} 을 지킨다(F05).
 */
final class CandidateScorer {

    static final double SOURCE_STEP = 1.0;
    static final double DISTANCE_WEIGHT = 0.5;
    static final double TAG_MATCH_BONUS = 0.2;
    static final int MAX_TAG_MATCHES = 2;
    static final double RADIUS_DEGREES = 0.045;

    private CandidateScorer() {
    }

    static double courseScore(DataSource source) {
        return sourceScore(source);
    }

    static double poiScore(DataSource source, double proximity, int matchedTags) {
        int cappedMatches = Math.min(matchedTags, MAX_TAG_MATCHES);
        return sourceScore(source) + DISTANCE_WEIGHT * proximity + TAG_MATCH_BONUS * cappedMatches;
    }

    /** 체비셰프 위경도 거리(상자 필터와 같은 기준)를 반경으로 나눠 중심 1.0, 가장자리·바깥 0.0 으로 만든다. */
    static double proximity(GeoPointDto anchor, GeoPointDto point) {
        double offset = Math.max(Math.abs(point.lat() - anchor.lat()), Math.abs(point.lng() - anchor.lng()));
        return 1.0 - Math.min(1.0, offset / RADIUS_DEGREES);
    }

    /** 취향 토큰 중 POI tags 토큰과 정확히 같은 것의 개수(상한 없음 — 상한은 poiScore 가 적용). */
    static int matchedTagCount(Set<String> preferenceTokens, String poiTags) {
        if (preferenceTokens.isEmpty()) {
            return 0;
        }
        return (int) TagTokens.split(poiTags).stream().filter(preferenceTokens::contains).count();
    }

    private static double sourceScore(DataSource source) {
        return (DataSource.values().length - source.priority()) * SOURCE_STEP;
    }
}
