package com.npjourney.pipeline.engine;

import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.engine.EngineRuleProperties.StaminaLimit;
import java.util.List;

/**
 * 체력 상한과 귀가 마감을 만족할 때까지 체류 축소, 후보 교체, 방문 제거 순으로 일정을 보정한다.
 */
final class ConstraintFitter {

    ConstraintFitter(TimeslotAssigner assigner, ConstraintValidator validator, StayTimePolicy stayTimePolicy) {
        throw new UnsupportedOperationException("S4");
    }

    FittedPlan fit(PlanInputDto input, List<RankedVisit> selected, TravelTimeMatrix matrix, StaminaLimit limit) {
        throw new UnsupportedOperationException("S4");
    }
}
