package com.npjourney.pipeline.orchestration;

import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.journey.entity.Journey;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.session.entity.SessionCondition;
import org.springframework.stereotype.Component;

/** 세션·타임라인으로 소유자 미연결 Journey 와 JourneyItem 을 만드는 순수 계산. */
@Component
public class JourneyAssembler {

    private static final String NOT_IMPLEMENTED = "S4";

    public Journey assemble(SessionCondition session, ScheduleWindow window, AssembledPlanInput plan,
            TimelineDto timeline) {
        throw new UnsupportedOperationException(NOT_IMPLEMENTED);
    }

    static String titleOf(ParkName region, DurationType durationType) {
        throw new UnsupportedOperationException(NOT_IMPLEMENTED);
    }
}
