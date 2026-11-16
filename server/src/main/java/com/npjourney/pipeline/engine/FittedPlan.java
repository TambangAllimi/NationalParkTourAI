package com.npjourney.pipeline.engine;

import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TimelineDto;
import java.util.List;
import java.util.Objects;

/**
 * 보정·식사 삽입 단계가 주고받는 결과(방문 목록, 방문별 체류 분, 타임라인).
 */
record FittedPlan(List<PlaceCandidateDto> visits, List<Integer> stayMinutes, TimelineDto timeline) {

    FittedPlan {
        visits = List.copyOf(visits);
        stayMinutes = List.copyOf(stayMinutes);
        Objects.requireNonNull(timeline, "timeline");
        if (visits.size() != stayMinutes.size()) {
            throw new IllegalArgumentException(
                    "visits(" + visits.size() + ") 와 stayMinutes(" + stayMinutes.size() + ") 의 크기가 다릅니다.");
        }
    }
}
