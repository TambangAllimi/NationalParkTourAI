package com.npjourney.pipeline.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.npjourney.record.repository.EventLogRepository;
import com.npjourney.record.service.StoryGeneration;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** Step F 설정 바인딩·빈 구성(AC-ST-E4 바인딩, AC-ST-H3 뒤 절반). ApplicationContextRunner 만 쓰고 연결하지 않는다. */
@DisplayName("Step F 설정 바인딩·StoryGeneration 빈 구성")
class StoryContextTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
			.withUserConfiguration(LlmConfig.class, StoryGenerationService.class)
			.withBean(EventLogRepository.class, () -> mock(EventLogRepository.class));

	@Test
	@DisplayName("AC-ST-E4 app.llm.story-read-timeout=20s·app.llm.read-timeout=5s → 바인딩 값 20초·5초(정규 생성자 바인딩)")
	void bindsStoryReadTimeout() {
		runner.withPropertyValues("app.llm.story-read-timeout=20s", "app.llm.read-timeout=5s").run(context -> {
			assertThat(context).hasNotFailed();
			LlmProperties properties = context.getBean(LlmProperties.class);
			assertThat(properties.storyReadTimeout()).isEqualTo(Duration.ofSeconds(20));
			assertThat(properties.readTimeout()).isEqualTo(Duration.ofSeconds(5));
		});
	}

	@Test
	@DisplayName("AC-ST-E4 story-read-timeout 미설정 → 기본 50초, 0s 면 기동 실패")
	void defaultAndInvalidStoryReadTimeout() {
		runner.run(context -> assertThat(context.getBean(LlmProperties.class).storyReadTimeout())
				.isEqualTo(Duration.ofSeconds(50)));
		runner.withPropertyValues("app.llm.story-read-timeout=0s").run(context -> assertThat(context).hasFailed());
	}

	@Test
	@DisplayName("AC-ST-H3 StoryGeneration 빈 1개 = StoryGenerationService, OllamaChatModel 빈 1개, 닿지 않는 base-url 로도 기동(연결 없음)")
	void registersSingleStoryGeneration() {
		runner.withPropertyValues("app.llm.base-url=http://127.0.0.1:1").run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context.getBeansOfType(StoryGeneration.class)).hasSize(1);
			assertThat(context.getBean(StoryGeneration.class)).isInstanceOf(StoryGenerationService.class);
			assertThat(context.getBeansOfType(OllamaChatModel.class)).hasSize(1);
			assertThat(context.getBeansOfType(LlmClient.class)).hasSize(1);
		});
	}
}
