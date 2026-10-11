package com.npjourney.pipeline.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.pipeline.engine.EngineRuleProperties.MealWindow;
import com.npjourney.pipeline.engine.EngineRuleProperties.StaminaLimit;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

@DisplayName("EngineRuleProperties 설정 record (AC-CF1~CF5)")
class EngineRulePropertiesTest {

	private static final MealWindow LUNCH = new MealWindow(LocalTime.of(11, 30), LocalTime.of(13, 30));
	private static final MealWindow DINNER = new MealWindow(LocalTime.of(17, 30), LocalTime.of(19, 30));

	private static MealWindow window(int startHour, int startMinute, int endHour, int endMinute) {
		return new MealWindow(LocalTime.of(startHour, startMinute), LocalTime.of(endHour, endMinute));
	}

	// ---- AC-CF1 ----

	@Test
	@DisplayName("AC-CF1: defaults() — LIGHT(30,300), NORMAL(60,480), ACTIVE(90,600)")
	void acCf1_defaultStaminaLimits() {
		Map<StaminaLevel, StaminaLimit> limits = EngineRuleProperties.defaults().staminaLimits();

		assertThat(limits).containsOnlyKeys(StaminaLevel.LIGHT, StaminaLevel.NORMAL, StaminaLevel.ACTIVE);
		assertThat(limits.get(StaminaLevel.LIGHT)).isEqualTo(new StaminaLimit(30, 300));
		assertThat(limits.get(StaminaLevel.NORMAL)).isEqualTo(new StaminaLimit(60, 480));
		assertThat(limits.get(StaminaLevel.ACTIVE)).isEqualTo(new StaminaLimit(90, 600));
	}

	@Test
	@DisplayName("AC-CF1: defaults() — 식사 창은 [11:30,13:30), [17:30,19:30) 2개(점심 → 저녁 순)")
	void acCf1_defaultMealWindows() {
		assertThat(EngineRuleProperties.defaults().mealWindows()).containsExactly(LUNCH, DINNER);
	}

	@Test
	@DisplayName("AC-CF1: defaults() 는 new EngineRuleProperties(null, null) 과 equals")
	void acCf1_defaultsEqualsNullArguments() {
		assertThat(EngineRuleProperties.defaults()).isEqualTo(new EngineRuleProperties(null, null));
	}

	// ---- AC-CF2 ----

	@Test
	@DisplayName("AC-CF2: 일부 키만 주면 그 키만 덮어쓰고 NORMAL·ACTIVE·창은 기본값 (접근자 맵은 3키)")
	void acCf2_partialOverrideMergesPerKey() {
		EngineRuleProperties rules = new EngineRuleProperties(
				Map.of(StaminaLevel.LIGHT, new StaminaLimit(20, 200)), null);

		assertThat(rules.staminaLimits()).containsOnlyKeys(
				StaminaLevel.LIGHT, StaminaLevel.NORMAL, StaminaLevel.ACTIVE);
		assertThat(rules.staminaLimits().get(StaminaLevel.LIGHT)).isEqualTo(new StaminaLimit(20, 200));
		assertThat(rules.staminaLimits().get(StaminaLevel.NORMAL)).isEqualTo(new StaminaLimit(60, 480));
		assertThat(rules.staminaLimits().get(StaminaLevel.ACTIVE)).isEqualTo(new StaminaLimit(90, 600));
		assertThat(rules.mealWindows()).containsExactly(LUNCH, DINNER);
	}

	@Test
	@DisplayName("AC-CF2: 접근자 맵·목록을 수정하면 UnsupportedOperationException (가변 원본을 넘겨도)")
	void acCf2_accessorCollectionsAreUnmodifiable() {
		Map<StaminaLevel, StaminaLimit> sourceLimits = new HashMap<>();
		sourceLimits.put(StaminaLevel.LIGHT, new StaminaLimit(20, 200));
		List<MealWindow> sourceWindows = new ArrayList<>(List.of(LUNCH));
		EngineRuleProperties rules = new EngineRuleProperties(sourceLimits, sourceWindows);

		assertThatThrownBy(() -> rules.staminaLimits().put(StaminaLevel.NORMAL, new StaminaLimit(1, 1)))
				.isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> rules.mealWindows().add(DINNER))
				.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	@DisplayName("AC-CF2: 넘긴 원본 맵·목록을 나중에 바꿔도 설정에 영향이 없다")
	void acCf2_sourceChangesDoNotLeak() {
		Map<StaminaLevel, StaminaLimit> sourceLimits = new HashMap<>();
		sourceLimits.put(StaminaLevel.LIGHT, new StaminaLimit(20, 200));
		List<MealWindow> sourceWindows = new ArrayList<>(List.of(LUNCH));
		EngineRuleProperties rules = new EngineRuleProperties(sourceLimits, sourceWindows);

		sourceLimits.put(StaminaLevel.LIGHT, new StaminaLimit(99, 999));
		sourceLimits.put(StaminaLevel.ACTIVE, new StaminaLimit(98, 998));
		sourceWindows.add(DINNER);

		assertThat(rules.staminaLimits().get(StaminaLevel.LIGHT)).isEqualTo(new StaminaLimit(20, 200));
		assertThat(rules.staminaLimits().get(StaminaLevel.ACTIVE)).isEqualTo(new StaminaLimit(90, 600));
		assertThat(rules.mealWindows()).containsExactly(LUNCH);
	}

	// ---- AC-CF3 ----

	static Stream<Arguments> invalidLimits() {
		return Stream.of(
				Arguments.of(0, 300),
				Arguments.of(30, 0),
				Arguments.of(-1, 300),
				Arguments.of(30, -1));
	}

	@ParameterizedTest(name = "AC-CF3: StaminaLimit({0}, {1}) 는 IllegalArgumentException, 메시지에 키 이름(LIGHT) 포함")
	@MethodSource("invalidLimits")
	void acCf3_nonPositiveLimitIsRejected(int maxLegTravelMin, int maxTourMin) {
		assertThatThrownBy(() -> new EngineRuleProperties(
				Map.of(StaminaLevel.LIGHT, new StaminaLimit(maxLegTravelMin, maxTourMin)), null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("LIGHT");
	}

	@Test
	@DisplayName("AC-CF3: 키 이름은 값이 잘못된 키의 이름이다 (ACTIVE)")
	void acCf3_messageNamesTheOffendingKey() {
		assertThatThrownBy(() -> new EngineRuleProperties(
				Map.of(StaminaLevel.ACTIVE, new StaminaLimit(0, 600)), null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("ACTIVE");
	}

	@Test
	@DisplayName("AC-CF3: 맵 값이 null 이면 IllegalArgumentException")
	void acCf3_nullMapValueIsRejected() {
		Map<StaminaLevel, StaminaLimit> limits = new HashMap<>();
		limits.put(StaminaLevel.LIGHT, null);

		assertThatThrownBy(() -> new EngineRuleProperties(limits, null))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("AC-CF3: StaminaLimit(1, 1) 은 허용된다 (경계)")
	void acCf3_minimumPositiveLimitIsAccepted() {
		assertThatCode(() -> new EngineRuleProperties(Map.of(StaminaLevel.LIGHT, new StaminaLimit(1, 1)), null))
				.doesNotThrowAnyException();
	}

	// ---- AC-CF4 ----

	@Test
	@DisplayName("AC-CF4: 시작이 끝보다 늦은 창(13:30~11:30)은 IllegalArgumentException")
	void acCf4_reversedWindowIsRejected() {
		assertThatThrownBy(() -> new EngineRuleProperties(null, List.of(window(13, 30, 11, 30))))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("AC-CF4: 시작과 끝이 같은 창(12:00~12:00)은 IllegalArgumentException")
	void acCf4_emptyWindowIsRejected() {
		assertThatThrownBy(() -> new EngineRuleProperties(null, List.of(window(12, 0, 12, 0))))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("AC-CF4: 초가 0 이 아닌 시각은 IllegalArgumentException")
	void acCf4_windowWithSecondsIsRejected() {
		assertThatThrownBy(() -> new EngineRuleProperties(null,
				List.of(new MealWindow(LocalTime.of(11, 30, 15), LocalTime.of(13, 30)))))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("AC-CF4: 나노초가 0 이 아닌 시각은 IllegalArgumentException")
	void acCf4_windowWithNanosIsRejected() {
		assertThatThrownBy(() -> new EngineRuleProperties(null,
				List.of(new MealWindow(LocalTime.of(11, 30), LocalTime.of(13, 30, 0, 1)))))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("AC-CF4: 시간순이 아닌 목록 [저녁, 점심] 은 IllegalArgumentException")
	void acCf4_unsortedWindowsAreRejected() {
		assertThatThrownBy(() -> new EngineRuleProperties(null, List.of(DINNER, LUNCH)))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("AC-CF4: 겹치는 목록 [11:30~13:30, 13:00~14:00] 은 IllegalArgumentException")
	void acCf4_overlappingWindowsAreRejected() {
		assertThatThrownBy(() -> new EngineRuleProperties(null, List.of(LUNCH, window(13, 0, 14, 0))))
				.isInstanceOf(IllegalArgumentException.class);
	}

	@Test
	@DisplayName("AC-CF4: 끝과 시작이 맞닿는 목록 [11:30~13:30, 13:30~15:00] 은 허용")
	void acCf4_touchingWindowsAreAccepted() {
		assertThatCode(() -> new EngineRuleProperties(null, List.of(LUNCH, window(13, 30, 15, 0))))
				.doesNotThrowAnyException();
	}

	@Test
	@DisplayName("AC-CF4: 목록에 null 원소가 있으면 NullPointerException")
	void acCf4_nullWindowElementIsRejected() {
		List<MealWindow> withNull = Arrays.asList(LUNCH, null);

		assertThatThrownBy(() -> new EngineRuleProperties(null, withNull))
				.isInstanceOf(NullPointerException.class);
	}

	// ---- AC-CF5 ----

	@Test
	@DisplayName("AC-CF5: mealWindows=List.of() 는 창 0개(규칙 끔)")
	void acCf5_emptyListMeansNoWindows() {
		assertThat(new EngineRuleProperties(null, List.of()).mealWindows()).isEmpty();
	}

	@Test
	@DisplayName("AC-CF5: mealWindows=null 은 기본 2개")
	void acCf5_nullListMeansDefaultWindows() {
		assertThat(new EngineRuleProperties(null, null).mealWindows()).containsExactly(LUNCH, DINNER);
	}

	@Test
	@DisplayName("AC-CF5: 창 1개([12:00,13:00))만 지정하면 그 창만 담긴다")
	void acCf5_singleWindowIsKept() {
		MealWindow noon = window(12, 0, 13, 0);

		assertThat(new EngineRuleProperties(null, List.of(noon)).mealWindows()).containsExactly(noon);
	}
}
