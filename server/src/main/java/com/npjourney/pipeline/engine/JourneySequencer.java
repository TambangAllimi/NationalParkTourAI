package com.npjourney.pipeline.engine;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import java.util.List;

/**
 * 카테고리 순서로 순위를 만들고, 카테고리마다 상위 후보 풀 안에서 직전 위치 최근접 1곳을 고른다.
 */
final class JourneySequencer {

    /** PlaceCategory 선언 순서와 다르므로 ordinal 대신 이 목록을 쓴다. */
    static final List<PlaceCategory> CATEGORY_ORDER = List.of(
            PlaceCategory.TRAIL,
            PlaceCategory.FOOD,
            PlaceCategory.SIGHTSEEING,
            PlaceCategory.EXPERIENCE,
            PlaceCategory.COMMERCIAL,
            PlaceCategory.LODGING);

    static final int NEAREST_POOL_SIZE = 3;

    List<CategoryRanking> rank(List<ScoredCandidate> scored) {
        throw new UnsupportedOperationException("S4");
    }

    List<PlaceCandidateDto> select(GeoPointDto origin, List<CategoryRanking> rankings, TravelTimeMatrix matrix) {
        throw new UnsupportedOperationException("S4");
    }
}
