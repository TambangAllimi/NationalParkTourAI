package com.npjourney.pipeline.engine;

import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import java.util.List;

/**
 * 방문 목록에 도착·출발 시각과 구간 이동시간을 배정해 타임라인을 만든다.
 */
final class TimeslotAssigner {

    private final StayTimePolicy stayTimePolicy;

    TimeslotAssigner(StayTimePolicy stayTimePolicy) {
        this.stayTimePolicy = stayTimePolicy;
    }

    TimelineDto assign(PlanInputDto input, List<PlaceCandidateDto> visits, TravelTimeMatrix matrix) {
        throw new UnsupportedOperationException("S4");
    }
}
