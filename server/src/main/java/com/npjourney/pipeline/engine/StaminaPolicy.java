package com.npjourney.pipeline.engine;

import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.pipeline.engine.EngineRuleProperties.StaminaLimit;
import java.util.Map;
import java.util.Objects;

/**
 * 체력 단계를 상한으로 바꾼다. 단계가 null 이면 NORMAL 로 처리한다(AT-13 게스트 기본값).
 */
final class StaminaPolicy {

    private final Map<StaminaLevel, StaminaLimit> limits;

    StaminaPolicy(EngineRuleProperties rules) {
        this.limits = Objects.requireNonNull(rules, "rules").staminaLimits();
    }

    /** AT-13 의 유일한 격리 지점. 동반자 추정 등 규칙이 바뀌면 이 메서드만 바꾼다. */
    static StaminaLevel effectiveLevelOf(StaminaLevel level) {
        return level == null ? StaminaLevel.NORMAL : level;
    }

    StaminaLimit limitOf(StaminaLevel level) {
        return limits.get(effectiveLevelOf(level));
    }
}
