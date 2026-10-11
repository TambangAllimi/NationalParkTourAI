package com.npjourney.pipeline.engine;

import com.npjourney.pipeline.dto.PlaceCandidateDto;

/**
 * 선택된 방문 후보와 그 카테고리 순위의 짝.
 */
record RankedVisit(CategoryRanking ranking, PlaceCandidateDto candidate) {
}
