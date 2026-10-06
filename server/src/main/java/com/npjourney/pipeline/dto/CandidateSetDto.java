package com.npjourney.pipeline.dto;

import com.npjourney.common.enums.RelaxationStage;
import java.util.List;
import java.util.Objects;

/**
 * Step B 결과. candidates 는 평탄 목록이며 같은 category 안에서 score 내림차순이다.
 * fallbackThemeIds 는 THEME_FALLBACK 일 때만 값이 있을 수 있다.
 */
public record CandidateSetDto(
        List<PlaceCandidateDto> candidates,
        RelaxationStage stage,
        List<Long> fallbackThemeIds) {

    public CandidateSetDto {
        candidates = List.copyOf(Objects.requireNonNull(candidates, "candidates"));
        Objects.requireNonNull(stage, "stage");
        fallbackThemeIds = fallbackThemeIds == null ? List.of() : List.copyOf(fallbackThemeIds);
    }
}
