package com.npjourney.pipeline.engine;

import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.engine.EngineRuleProperties.MealWindow;
import com.npjourney.pipeline.engine.EngineRuleProperties.StaminaLimit;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 식사 시간대에 걸린 FOOD 가 없는 창에 쓰지 않은 FOOD 를 기존 방문 사이에 끼워 넣는다.
 */
final class MealPlanner {

    MealPlanner(TimeslotAssigner assigner, ConstraintValidator validator, StayTimePolicy stayTimePolicy,
            EngineRuleProperties rules) {
        throw new UnsupportedOperationException("S4");
    }

    FittedPlan insertMeals(PlanInputDto input, List<CategoryRanking> rankings, FittedPlan plan,
            TravelTimeMatrix matrix, StaminaLimit limit) {
        throw new UnsupportedOperationException("S4");
    }

    static boolean isApplicable(MealWindow window, OffsetDateTime startTime, OffsetDateTime endTime,
            int minimumFoodStayMin) {
        throw new UnsupportedOperationException("S4");
    }
}
