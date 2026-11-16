package com.npjourney.pipeline.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;

import com.npjourney.record.repository.EventLogRepository;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/** LlmConfig 빈 그래프(AC-EX-P3·P4). ApplicationContextRunner 만 쓰고 네트워크에 연결하지 않는다. */
@DisplayName("LlmConfig 빈 구성")
class LlmConfigContextTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
			.withUserConfiguration(LlmConfig.class)
			.withBean(EventLogRepository.class, () -> mock(EventLogRepository.class));

	@Test
	@DisplayName("AC-EX-P3 활성 프로필 없음: LlmClient 1개(EventLoggingLlmClient), OllamaChatModel 1개, LlmProperties 기본값")
	void buildsSingleLlmClient() {
		runner.run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context.getBeansOfType(LlmClient.class)).hasSize(1);
			assertThat(context.getBean(LlmClient.class)).isInstanceOf(EventLoggingLlmClient.class);
			assertThat(context.getBeansOfType(OllamaChatModel.class)).hasSize(1);
			assertThat(context.getBean(LlmProperties.class)).isEqualTo(LlmProperties.defaults());
		});
	}

	@Test
	@DisplayName("AC-EX-P3 app.llm.* 값이 바인딩되고 닿지 않는 base-url 이어도 기동한다(기동 중 연결 없음)")
	void bindsPropertiesWithoutConnecting() {
		runner.withPropertyValues("app.llm.read-timeout=5s", "app.llm.base-url=http://127.0.0.1:1")
				.run(context -> {
					assertThat(context).hasNotFailed();
					LlmProperties properties = context.getBean(LlmProperties.class);
					assertThat(properties.readTimeout()).isEqualTo(Duration.ofSeconds(5));
					assertThat(properties.baseUrl()).isEqualTo("http://127.0.0.1:1");
					assertThat(properties.model()).isEqualTo(LlmProperties.DEFAULT_MODEL);
				});
	}

	@Test
	@DisplayName("AC-EX-P3 잘못된 값(read-timeout=0s)이면 기동이 실패한다")
	void invalidPropertyFailsStartup() {
		runner.withPropertyValues("app.llm.read-timeout=0s")
				.run(context -> assertThat(context).hasFailed());
	}

	@Test
	@DisplayName("AC-EX-P4 fake 프로필이면 LlmClient·OllamaChatModel·LlmProperties 빈이 없다")
	void fakeProfileRegistersNothing() {
		runner.withPropertyValues("spring.profiles.active=fake").run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context).doesNotHaveBean(LlmClient.class);
			assertThat(context).doesNotHaveBean(OllamaChatModel.class);
			assertThat(context).doesNotHaveBean(LlmProperties.class);
		});
	}
}
