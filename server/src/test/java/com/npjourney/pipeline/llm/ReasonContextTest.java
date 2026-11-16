package com.npjourney.pipeline.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.npjourney.pipeline.port.ReasonGeneration;
import com.npjourney.record.repository.EventLogRepository;
import java.time.Clock;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.convert.ApplicationConversionService;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * ReasonGenerationService 빈 구성(AC-RE-H4). ApplicationContextRunner 만 쓰고 네트워크에 연결하지 않는다.
 * 컨텍스트 러너는 Boot 변환기를 등록하지 않아 @Value Duration("PT30S"·"10s") 변환을 위해 직접 등록한다(Handoff 가정 A13).
 */
@DisplayName("ReasonGenerationService 빈 구성")
class ReasonContextTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
			.withInitializer(context -> context.getBeanFactory()
					.setConversionService(ApplicationConversionService.getSharedInstance()))
			.withUserConfiguration(LlmConfig.class, ReasonGenerationService.class)
			.withBean(EventLogRepository.class, () -> mock(EventLogRepository.class))
			.withBean(Clock.class, Clock::systemUTC);

	@Test
	@DisplayName("AC-RE-H4 ReasonGeneration 빈 1개(ReasonGenerationService), 기본 budget() 28초, 닿지 않는 base-url 로도 기동")
	void registersSingleReasonGeneration() {
		runner.withPropertyValues("app.llm.base-url=http://127.0.0.1:1").run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context.getBeansOfType(ReasonGeneration.class)).hasSize(1);
			assertThat(context.getBean(ReasonGeneration.class)).isInstanceOf(ReasonGenerationService.class);
			assertThat(context.getBean(ReasonGenerationService.class).budget()).isEqualTo(Duration.ofSeconds(28));
		});
	}

	@Test
	@DisplayName("AC-RE-H4 app.journey.reason-timeout=10s → budget() 8초")
	void bindsCallerTimeout() {
		runner.withPropertyValues("app.journey.reason-timeout=10s").run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context.getBean(ReasonGenerationService.class).budget()).isEqualTo(Duration.ofSeconds(8));
		});
	}
}
