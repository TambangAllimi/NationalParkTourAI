package com.npjourney.pipeline.engine;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.pipeline.engine.EngineRuleProperties.StaminaLimit;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

@DisplayName("StaminaPolicy — AT-13 게스트 기본값 격리 (AC-AT1, AC-AT2)")
class StaminaPolicyTest {

	private static final StaminaLimit NORMAL_LIMIT = new StaminaLimit(60, 480);

	@Test
	@DisplayName("AC-AT1: effectiveLevelOf(null) 은 NORMAL 이다")
	void acAt1_nullBecomesNormal() {
		assertThat(StaminaPolicy.effectiveLevelOf(null)).isEqualTo(StaminaLevel.NORMAL);
	}

	@ParameterizedTest(name = "AC-AT1: effectiveLevelOf({0}) 은 {0} 그대로다")
	@EnumSource(StaminaLevel.class)
	void acAt1_givenLevelIsKept(StaminaLevel level) {
		assertThat(StaminaPolicy.effectiveLevelOf(level)).isEqualTo(level);
	}

	@Test
	@DisplayName("AC-AT2: 기본 규칙에서 limitOf(null) == StaminaLimit(60, 480) == limitOf(NORMAL)")
	void acAt2_nullLimitEqualsNormalLimit() {
		StaminaPolicy policy = new StaminaPolicy(EngineRuleProperties.defaults());

		assertThat(policy.limitOf(null)).isEqualTo(NORMAL_LIMIT);
		assertThat(policy.limitOf(null)).isEqualTo(policy.limitOf(StaminaLevel.NORMAL));
	}

	@Test
	@DisplayName("AC-AT2: NORMAL 상한을 바꾼 설정이면 limitOf(null) 도 바뀐 NORMAL 상한이다 (null → NORMAL 은 설정을 거친다)")
	void acAt2_nullLimitFollowsConfiguredNormalLimit() {
		StaminaLimit custom = new StaminaLimit(50, 400);
		EngineRuleProperties rules = new EngineRuleProperties(Map.of(StaminaLevel.NORMAL, custom), null);

		assertThat(new StaminaPolicy(rules).limitOf(null)).isEqualTo(custom);
	}
}
