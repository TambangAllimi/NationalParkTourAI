package com.npjourney.pipeline.rating;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.npjourney.pipeline.fake.FakeRatingWeightProvider;
import com.npjourney.pipeline.port.RatingWeightProvider;
import com.npjourney.record.repository.PlaceRatingRepository;
import java.time.Clock;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.ComponentScan.Filter;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;

/**
 * 프로필별 RatingWeightProvider 빈 등록(AC-RW-W1). 실구현 전체 컨텍스트는 Ollama·외부 API 설정이 필요해,
 * fake·rating 두 패키지에서 RatingWeightProvider 구현체만 스캔하는 작은 컨텍스트로 프로필 규칙을 확인한다.
 */
@DisplayName("RatingWeightProvider 프로필별 빈 등록")
class RatingWeightRegistrationTest {

	@Configuration(proxyBeanMethods = false)
	@ComponentScan(basePackageClasses = { FakeRatingWeightProvider.class, RatingWeightService.class },
			useDefaultFilters = false,
			includeFilters = @Filter(type = FilterType.ASSIGNABLE_TYPE, classes = RatingWeightProvider.class))
	static class ProviderScan {
	}

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
			.withUserConfiguration(ProviderScan.class)
			.withBean(PlaceRatingRepository.class, () -> mock(PlaceRatingRepository.class))
			.withBean(Clock.class, Clock::systemUTC);

	@Test
	@DisplayName("AC-RW-W1 프로필 없음 → RatingWeightProvider 빈은 RatingWeightService 하나")
	void defaultProfileRegistersRealService() {
		runner.run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context.getBeansOfType(RatingWeightProvider.class)).hasSize(1)
					.allSatisfy((name, bean) -> assertThat(bean).isInstanceOf(RatingWeightService.class));
		});
	}

	@Test
	@DisplayName("AC-RW-W1 fake 프로필 → RatingWeightProvider 빈은 FakeRatingWeightProvider 하나")
	void fakeProfileRegistersFakeOnly() {
		runner.withInitializer(context -> context.getEnvironment().setActiveProfiles("fake")).run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context.getBeansOfType(RatingWeightProvider.class)).hasSize(1)
					.allSatisfy((name, bean) -> assertThat(bean).isInstanceOf(FakeRatingWeightProvider.class));
			assertThat(context.getBeanNamesForType(RatingWeightService.class)).isEmpty();
		});
	}
}
