package com.npjourney.pipeline.orchestration;

import com.npjourney.common.enums.RestLevel;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.port.GeocodeClient;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.user.repository.UserProfileRepository;
import java.time.Clock;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;

/** 세션 조건과 후보로 일정 창과 PlanInputDto 를 조립한다(출발지 체인·기본값 포함). */
@Component
@RequiredArgsConstructor
public class PlanInputAssembler {

    public static final String INVALID_WINDOW_MESSAGE = "가용 시간의 종료 시각은 시작 시각보다 늦어야 합니다.";

    static final ZoneId ZONE = ZoneId.of("Asia/Seoul");
    static final LocalTime DEFAULT_START = LocalTime.of(9, 0);
    static final LocalTime DEFAULT_END = LocalTime.of(18, 0);
    static final int BASIC_REST_MIN = 15;
    static final int OFTEN_REST_MIN = 30;

    private static final String NOT_IMPLEMENTED = "S4";

    private final Clock clock;
    private final GeocodeClient geocodeClient;
    private final UserProfileRepository userProfileRepository;

    public ScheduleWindow resolveWindow(SessionCondition session) {
        throw new UnsupportedOperationException(NOT_IMPLEMENTED);
    }

    public AssembledPlanInput assemble(SessionCondition session, String userId, ScheduleWindow window,
            List<PlaceCandidateDto> candidates) {
        throw new UnsupportedOperationException(NOT_IMPLEMENTED);
    }

    static Integer restMinOf(RestLevel level) {
        if (level == null) {
            return null;
        }
        return switch (level) {
            case BASIC -> BASIC_REST_MIN;
            case OFTEN -> OFTEN_REST_MIN;
        };
    }
}
