package com.npjourney.pipeline.engine;

import static com.npjourney.pipeline.engine.EngineFixtures.poi;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.PlaceCategory;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** AC-P7: 설정 바인딩. DB·Docker 없이 ApplicationContextRunner 로만 확인한다. */
@DisplayName("StayTimeProperties 바인딩 (AC-P7, ApplicationContextRunner)")
class StayTimePropertiesBindingTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
			.withUserConfiguration(JourneyEngineConfig.class, StayTimePolicy.class);

	@Test
	@DisplayName("AC-P7(i): 속성이 없으면 StayTimePolicy 빈 1개, 코드 기본값 적용(FOOD 60, LODGING 0)")
	void noPropertiesUsesCodeDefaults() {
		runner.run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context).hasSingleBean(StayTimePolicy.class);
			StayTimePolicy policy = context.getBean(StayTimePolicy.class);
			assertThat(policy.stayMinOf(poi(11L, PlaceCategory.FOOD, 0.5, null))).isEqualTo(60);
			assertThat(policy.stayMinOf(poi(51L, PlaceCategory.LODGING, 0.5, null))).isZero();
		});
	}

	@Test
	@DisplayName("AC-P7(ii): default-minutes.FOOD=45 이면 FOOD 후보(stayMin·durationMin null) stayMinOf == 45")
	void foodOverrideIsBound() {
		runner.withPropertyValues("app.engine.stay-time.default-minutes.FOOD=45").run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context.getBean(StayTimeProperties.class).defaultMinutes().get(PlaceCategory.FOOD))
					.as("바인딩된 StayTimeProperties (Handoff 7.0 가정: enum 키 변환)")
					.isEqualTo(45);
			StayTimePolicy policy = context.getBean(StayTimePolicy.class);
			assertThat(policy.stayMinOf(poi(11L, PlaceCategory.FOOD, 0.5, null))).isEqualTo(45);
		});
	}

	@Test
	@DisplayName("AC-P7(iii): default-minutes.FOOD=-1 이면 컨텍스트 기동 실패")
	void negativeOverrideFailsStartup() {
		runner.withPropertyValues("app.engine.stay-time.default-minutes.FOOD=-1")
				.run(context -> assertThat(context).hasFailed());
	}
}
