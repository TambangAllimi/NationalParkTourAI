package com.npjourney.pipeline.engine;

import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.pipeline.engine.EngineRuleProperties.StaminaLimit;

/**
 * 체력 단계를 상한으로 바꾼다. 단계가 null 이면 NORMAL 로 처리한다(AT-13 게스트 기본값).
 */
final class StaminaPolicy {

    StaminaPolicy(EngineRuleProperties rules) {
        throw new UnsupportedOperationException("S4");
    }

    static StaminaLevel effectiveLevelOf(StaminaLevel level) {
        throw new UnsupportedOperationException("S4");
    }

    StaminaLimit limitOf(StaminaLevel level) {
        throw new UnsupportedOperationException("S4");
    }
}
