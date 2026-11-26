package com.npjourney.pipeline.engine;

import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import java.util.List;

/**
 * 한 카테고리 후보를 가중 점수 내림차순(동점은 입력 순서)으로 정렬한 순위 목록.
 */
record CategoryRanking(PlaceCategory category, List<PlaceCandidateDto> ranked) {

    CategoryRanking {
        ranked = List.copyOf(ranked);
    }
}
