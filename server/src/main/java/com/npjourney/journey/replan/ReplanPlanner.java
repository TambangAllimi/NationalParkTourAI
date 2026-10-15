package com.npjourney.journey.replan;

import com.npjourney.pipeline.engine.JourneyEngine;
import com.npjourney.pipeline.port.CandidateSearch;
import com.npjourney.pipeline.port.TravelTimeService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/**
 * 재계획 제안(EDT-05)과 확정(EDT-06)이 공유하는 단 하나의 계산 함수.
 * 후보 검색·이동시간 포트를 부르므로 트랜잭션 밖에서만 호출한다. 이 패키지에는 트랜잭션이 없다.
 */
@Component
@RequiredArgsConstructor
public class ReplanPlanner {

    /** 출발·귀가 정보(출발 시각·출발지·귀가 도착·항목 시각)가 없을 때. */
    public static final String MSG_NO_TIMING = "출발·귀가 정보가 없는 일정은 재계획할 수 없습니다.";
    /** 마감 안에 방문할 수 있는 장소가 없어 엔진이 빈 타임라인을 돌려줄 때. */
    public static final String MSG_NO_FIT = "남은 시간 안에 방문할 수 있는 장소가 없습니다. 사유를 바꿔 다시 시도해 주세요.";

    private final CandidateSearch candidateSearch;
    private final TravelTimeService travelTimeService;
    private final JourneyEngine journeyEngine;

    public ReplanPlan plan(ReplanContext context) {
        throw new UnsupportedOperationException("S4");
    }
}
