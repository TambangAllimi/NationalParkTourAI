package com.npjourney.pipeline.engine;

import com.npjourney.common.enums.StaminaLevel;
import java.time.LocalTime;
import java.util.EnumMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;

/**
 * 체력 단계별 이동·탐방 상한과 식사 시간대 설정(Spring 비의존, 빈으로 등록하지 않음).
 * 체력 상한은 코드 기본값과 키 단위로 병합해 3단계를 모두 가진 불변 맵으로 만들고, 잘못된 값이면 생성을 거부한다.
 *
 * @param staminaLimits 체력 단계별 상한. null 이면 코드 기본값
 * @param mealWindows   식사 창(시간순). null 이면 기본 2개, 빈 목록이면 식사 규칙을 끈다
 */
public record EngineRuleProperties(Map<StaminaLevel, StaminaLimit> staminaLimits, List<MealWindow> mealWindows) {

    private static final String LIMIT_KEY = "staminaLimits.";

    private static final StaminaLimit LIGHT_LIMIT = new StaminaLimit(30, 300);
    private static final StaminaLimit NORMAL_LIMIT = new StaminaLimit(60, 480);
    private static final StaminaLimit ACTIVE_LIMIT = new StaminaLimit(90, 600);

    private static final MealWindow LUNCH_WINDOW = new MealWindow(LocalTime.of(11, 30), LocalTime.of(13, 30));
    private static final MealWindow DINNER_WINDOW = new MealWindow(LocalTime.of(17, 30), LocalTime.of(19, 30));

    public EngineRuleProperties {
        staminaLimits = mergeStaminaLimits(staminaLimits);
        mealWindows = mealWindows == null ? defaultMealWindows() : validatedWindows(mealWindows);
    }

    public static EngineRuleProperties defaults() {
        return new EngineRuleProperties(null, null);
    }

    private static Map<StaminaLevel, StaminaLimit> defaultStaminaLimits() {
        Map<StaminaLevel, StaminaLimit> limits = new EnumMap<>(StaminaLevel.class);
        limits.put(StaminaLevel.LIGHT, LIGHT_LIMIT);
        limits.put(StaminaLevel.NORMAL, NORMAL_LIMIT);
        limits.put(StaminaLevel.ACTIVE, ACTIVE_LIMIT);
        return limits;
    }

    private static List<MealWindow> defaultMealWindows() {
        return List.of(LUNCH_WINDOW, DINNER_WINDOW);
    }

    private static Map<StaminaLevel, StaminaLimit> mergeStaminaLimits(Map<StaminaLevel, StaminaLimit> overrides) {
        Map<StaminaLevel, StaminaLimit> merged = defaultStaminaLimits();
        if (overrides != null) {
            for (StaminaLevel level : StaminaLevel.values()) {
                if (overrides.containsKey(level)) {
                    merged.put(level, overrides.get(level));
                }
            }
        }
        for (StaminaLevel level : StaminaLevel.values()) {
            requirePositive(level, merged.get(level));
        }
        return Map.copyOf(merged);
    }

    private static void requirePositive(StaminaLevel level, StaminaLimit limit) {
        if (limit == null) {
            throw new IllegalArgumentException(LIMIT_KEY + level.name() + " 은 null 일 수 없습니다.");
        }
        if (limit.maxLegTravelMin() <= 0 || limit.maxTourMin() <= 0) {
            throw new IllegalArgumentException(LIMIT_KEY + level.name() + " 의 상한은 1 이상이어야 합니다(현재 "
                    + limit.maxLegTravelMin() + ", " + limit.maxTourMin() + ").");
        }
    }

    /** 목록 null 원소는 List.copyOf 가 NullPointerException 으로 거부한다. 앞 창의 끝과 맞닿는 것은 허용한다. */
    private static List<MealWindow> validatedWindows(List<MealWindow> windows) {
        List<MealWindow> copied = List.copyOf(windows);
        for (int index = 1; index < copied.size(); index++) {
            MealWindow previous = copied.get(index - 1);
            MealWindow current = copied.get(index);
            if (current.start().isBefore(previous.end())) {
                throw new IllegalArgumentException("mealWindows[" + index + "](" + current.start() + "~"
                        + current.end() + ") 은 앞 창(" + previous.start() + "~" + previous.end()
                        + ") 뒤에 있어야 합니다(시간순, 비중첩).");
            }
        }
        return copied;
    }

    /** 방문 간 구간 하나의 이동 상한과 탐방 시간(체류+방문 간 이동) 상한. 둘 다 분, 상한과 같은 값은 허용한다. */
    public record StaminaLimit(int maxLegTravelMin, int maxTourMin) {
    }

    /** 하루 중 [start, end) 벽시계 구간. 분 단위 시각만 허용한다(초·나노 0). */
    public record MealWindow(LocalTime start, LocalTime end) {

        public MealWindow {
            Objects.requireNonNull(start, "start");
            Objects.requireNonNull(end, "end");
            requireWholeMinute("start", start);
            requireWholeMinute("end", end);
            if (!start.isBefore(end)) {
                throw new IllegalArgumentException(
                        "mealWindow 의 start(" + start + ") 는 end(" + end + ") 보다 이르러야 합니다.");
            }
        }

        private static void requireWholeMinute(String name, LocalTime time) {
            if (time.getSecond() != 0 || time.getNano() != 0) {
                throw new IllegalArgumentException(
                        "mealWindow 의 " + name + "(" + time + ") 는 분 단위여야 합니다(초·나노 0).");
            }
        }
    }
}
