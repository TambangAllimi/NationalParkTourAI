package com.npjourney.pipeline.engine;

import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TimelineDto;
import java.util.List;

/**
 * 보정·식사 삽입 단계가 주고받는 결과(방문 목록, 방문별 체류 분, 타임라인).
 */
record FittedPlan(List<PlaceCandidateDto> visits, List<Integer> stayMinutes, TimelineDto timeline) {
}
