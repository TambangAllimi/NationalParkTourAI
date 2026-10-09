package com.npjourney.pipeline.orchestration;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.pipeline.engine.JourneyEngine;
import com.npjourney.pipeline.port.CandidateSearch;
import com.npjourney.pipeline.port.TravelTimeService;
import com.npjourney.session.service.SessionConditionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/** JRN-01 생성 흐름(세션 확인, Step B, 조립, Step C, Step D, 조립, 저장)을 순서대로 부른다. 트랜잭션이 없다. */
@Service
@RequiredArgsConstructor
public class JourneyOrchestrator {

    public static final String NO_CANDIDATE_MESSAGE =
            "조건에 맞는 후보 장소를 찾을 수 없습니다. 조건을 바꿔 다시 시도해 주세요.";
    public static final String EMPTY_TIMELINE_MESSAGE =
            "가용 시간 안에 방문할 수 있는 장소가 없습니다. 시간을 늘려 다시 시도해 주세요.";

    private static final String NOT_IMPLEMENTED = "S4";

    private final SessionConditionService sessionConditionService;
    private final CurrentUserProvider currentUserProvider;
    private final CandidateSearch candidateSearch;
    private final PlanInputAssembler planInputAssembler;
    private final TravelTimeService travelTimeService;
    private final JourneyEngine journeyEngine;
    private final JourneyAssembler journeyAssembler;
    private final JourneyService journeyService;

    public JourneyResponseDto create(String sessionId) {
        throw new UnsupportedOperationException(NOT_IMPLEMENTED);
    }

    /** 후보 없음·빈 타임라인 거절 오류를 만든다. 최종 코드(NO_CANDIDATE_FOUND) 교체 지점이 이 한 곳이다. */
    private static BusinessException noCandidate(String message) {
        return new BusinessException(ErrorCode.INVALID_REQUEST, message);
    }
}
