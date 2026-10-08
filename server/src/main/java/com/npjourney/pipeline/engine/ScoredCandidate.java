package com.npjourney.pipeline.engine;

import com.npjourney.pipeline.dto.PlaceCandidateDto;
import java.util.Objects;

/**
 * 평점 가중치를 한 번 곱한 점수를 붙인 후보.
 */
record ScoredCandidate(PlaceCandidateDto candidate, double weightedScore) {

    ScoredCandidate {
        Objects.requireNonNull(candidate, "candidate");
    }
}
