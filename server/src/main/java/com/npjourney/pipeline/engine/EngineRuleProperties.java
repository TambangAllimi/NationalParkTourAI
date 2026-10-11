package com.npjourney.pipeline.engine;

import com.npjourney.common.enums.StaminaLevel;
import java.time.LocalTime;
import java.util.List;
import java.util.Map;

/**
 * 체력 단계별 이동·탐방 상한과 식사 시간대 설정(Spring 비의존, 빈으로 등록하지 않음).
 *
 * @param staminaLimits 체력 단계별 상한. null 이면 코드 기본값
 * @param mealWindows   식사 창(시간순). null 이면 기본 2개, 빈 목록이면 식사 규칙을 끈다
 */
public record EngineRuleProperties(Map<StaminaLevel, StaminaLimit> staminaLimits, List<MealWindow> mealWindows) {

    private static final StaminaLimit LIGHT_LIMIT = new StaminaLimit(30, 300);
    private static final StaminaLimit NORMAL_LIMIT = new StaminaLimit(60, 480);
    private static final StaminaLimit ACTIVE_LIMIT = new StaminaLimit(90, 600);

    private static final MealWindow LUNCH_WINDOW = new MealWindow(LocalTime.of(11, 30), LocalTime.of(13, 30));
    private static final MealWindow DINNER_WINDOW = new MealWindow(LocalTime.of(17, 30), LocalTime.of(19, 30));

    /** 키 병합·값 검증·불변 복사는 S4 에서 추가한다. 이 단계의 생성자는 null 을 기본값으로 바꾸기만 한다. */
    public EngineRuleProperties {
        staminaLimits = staminaLimits == null ? defaultStaminaLimits() : staminaLimits;
        mealWindows = mealWindows == null ? defaultMealWindows() : mealWindows;
    }

    public static EngineRuleProperties defaults() {
        return new EngineRuleProperties(null, null);
    }

    private static Map<StaminaLevel, StaminaLimit> defaultStaminaLimits() {
        return Map.of(
                StaminaLevel.LIGHT, LIGHT_LIMIT,
                StaminaLevel.NORMAL, NORMAL_LIMIT,
                StaminaLevel.ACTIVE, ACTIVE_LIMIT);
    }

    private static List<MealWindow> defaultMealWindows() {
        return List.of(LUNCH_WINDOW, DINNER_WINDOW);
    }

    /** 방문 간 구간 하나의 이동 상한과 탐방 시간(체류+방문 간 이동) 상한. 둘 다 분, 상한과 같은 값은 허용한다. */
    public record StaminaLimit(int maxLegTravelMin, int maxTourMin) {
    }

    /** 하루 중 [start, end) 벽시계 구간. */
    public record MealWindow(LocalTime start, LocalTime end) {
    }
}
