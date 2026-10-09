package com.npjourney.pipeline.orchestration;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.engine.JourneyEngine;
import com.npjourney.pipeline.port.CandidateSearch;
import com.npjourney.pipeline.port.TravelTimeService;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.session.service.SessionConditionService;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/** JRN-01 생성 흐름(세션 확인, Step B, 조립, Step C, Step D, 조립, 저장)을 순서대로 부른다. 트랜잭션이 없다. */
@Slf4j
@Service
@RequiredArgsConstructor
public class JourneyOrchestrator {

    public static final String NO_CANDIDATE_MESSAGE =
            "조건에 맞는 후보 장소를 찾을 수 없습니다. 조건을 바꿔 다시 시도해 주세요.";
    public static final String EMPTY_TIMELINE_MESSAGE =
            "가용 시간 안에 방문할 수 있는 장소가 없습니다. 시간을 늘려 다시 시도해 주세요.";

    private static final long NANOS_PER_MILLI = 1_000_000L;
    private static final String REASON_NO_CANDIDATE = "NO_CANDIDATE";
    private static final String REASON_EMPTY_TIMELINE = "EMPTY_TIMELINE";

    private final SessionConditionService sessionConditionService;
    private final CurrentUserProvider currentUserProvider;
    private final CandidateSearch candidateSearch;
    private final PlanInputAssembler planInputAssembler;
    private final TravelTimeService travelTimeService;
    private final JourneyEngine journeyEngine;
    private final JourneyAssembler journeyAssembler;
    private final JourneyService journeyService;

    public JourneyResponseDto create(String sessionId) {
        long startedAt = System.nanoTime();
        SessionCondition session = sessionConditionService.getOwnedSession(sessionId);
        String userId = currentUserProvider.require().userId();
        ScheduleWindow window = planInputAssembler.resolveWindow(session);

        CandidateSetDto candidateSet = candidateSearch.search(session);
        if (candidateSet.candidates().isEmpty()) {
            log.warn("journey.create.rejected reason={} stage={} candidates={} fallbackThemeCount={}",
                    REASON_NO_CANDIDATE, candidateSet.stage(), candidateSet.candidates().size(),
                    candidateSet.fallbackThemeIds().size());
            throw noCandidate(NO_CANDIDATE_MESSAGE);
        }

        AssembledPlanInput plan = planInputAssembler.assemble(session, userId, window, candidateSet.candidates());
        PlanInputDto input = plan.input();
        TravelTimeMatrix matrix = travelTimeService.buildMatrix(input.origin(), input.candidates(),
                input.transport());
        TimelineDto timeline = journeyEngine.plan(input, matrix);
        if (timeline.slots().isEmpty()) {
            log.warn("journey.create.rejected reason={} stage={} candidates={}", REASON_EMPTY_TIMELINE,
                    candidateSet.stage(), candidateSet.candidates().size());
            throw noCandidate(EMPTY_TIMELINE_MESSAGE);
        }

        Journey journey = journeyAssembler.assemble(session, window, plan, timeline);
        JourneyResponseDto response = journeyService.save(journey, userId, sessionId);
        log.info("journey.create.display_ms={} journeyId={} items={}",
                (System.nanoTime() - startedAt) / NANOS_PER_MILLI, response.journeyId(), response.items().size());
        return response;
    }

    /** 후보 없음·빈 타임라인 거절 오류를 만든다. 최종 코드(NO_CANDIDATE_FOUND) 교체 지점이 이 한 곳이다. */
    private static BusinessException noCandidate(String message) {
        return new BusinessException(ErrorCode.INVALID_REQUEST, message);
    }
}
