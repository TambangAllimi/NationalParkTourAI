package com.npjourney.pipeline.orchestration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.pipeline.engine.JourneyEngine;
import com.npjourney.pipeline.engine.JourneyEngineConfig;
import com.npjourney.pipeline.engine.StayTimePolicy;
import com.npjourney.pipeline.engine.StayTimeProperties;
import com.npjourney.pipeline.fake.FakeRatingWeightProvider;
import java.time.Clock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

@DisplayName("OrchestrationConfig 빈 등록 (ApplicationContextRunner, AC-Q3)")
class OrchestrationConfigTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
			.withUserConfiguration(JourneyEngineConfig.class, StayTimePolicy.class, OrchestrationConfig.class);

	/** FakeRatingWeightProvider 는 @Profile("fake") 이므로 fake 프로필을 켠 러너. */
	private ApplicationContextRunner withFakeProfile() {
		return runner.withUserConfiguration(FakeRatingWeightProvider.class)
				.withPropertyValues("spring.profiles.active=fake");
	}

	@Test
	@DisplayName("AC-Q3 RatingWeightProvider 가 있으면 JourneyEngine 1개, StayTimePolicy·StayTimeProperties 는 중복 등록되지 않는다")
	void registersSingleEngineAndPolicy() {
		withFakeProfile().run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context).hasSingleBean(JourneyEngine.class);
			assertThat(context).hasSingleBean(StayTimePolicy.class);
			assertThat(context).hasSingleBean(StayTimeProperties.class);
		});
	}

	@Test
	@DisplayName("AC-Q3 RatingWeightProvider 가 없으면(fake 프로필 없음) 컨텍스트 기동이 실패한다 — 의도된 동작(ports 2.6)")
	void failsWithoutRatingWeightProvider() {
		runner.run(context -> assertThat(context).hasFailed().getFailure().hasMessageContaining("RatingWeightProvider"));
	}

	@Test
	@DisplayName("AC-Q3·Q4 OrchestrationConfig 는 Clock 빈을 만들지 않는다(JwtConfig 의 UTC Clock 만 쓴다)")
	void doesNotRegisterClock() {
		withFakeProfile().run(context -> assertThat(context).doesNotHaveBean(Clock.class));
	}
}
