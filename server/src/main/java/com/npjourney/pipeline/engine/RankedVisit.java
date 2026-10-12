package com.npjourney.pipeline.engine;

import com.npjourney.pipeline.dto.PlaceCandidateDto;
import java.util.Objects;

/**
 * 선택된 방문 후보와 그 카테고리 순위의 짝.
 */
record RankedVisit(CategoryRanking ranking, PlaceCandidateDto candidate) {

    RankedVisit {
        Objects.requireNonNull(ranking, "ranking");
        Objects.requireNonNull(candidate, "candidate");
    }
}
