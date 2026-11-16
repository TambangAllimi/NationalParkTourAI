package com.npjourney.pipeline.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.params.provider.Arguments.arguments;

import java.time.Duration;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** app.llm.* 코드 기본값·검증(AC-EX-P1·P2). Spring 없음. */
@DisplayName("LlmProperties 기본값·검증")
class LlmPropertiesTest {

	@Test
	@DisplayName("AC-EX-P1 모두 null 이면 defaults() 와 같고 값은 Handoff 2.10 표와 같다")
	void nullsFallBackToDefaults() {
		LlmProperties properties = new LlmProperties(null, null, null, null, null);

		assertThat(properties).isEqualTo(LlmProperties.defaults());
		assertThat(properties.baseUrl()).isEqualTo("http://localhost:11434");
		assertThat(properties.model()).isEqualTo("exaone3.5:7.8b");
		assertThat(properties.connectTimeout()).isEqualTo(Duration.ofSeconds(2));
		assertThat(properties.readTimeout()).isEqualTo(Duration.ofSeconds(15));
		assertThat(properties.keepAlive()).isEqualTo("30m");
	}

	@Test
	@DisplayName("AC-EX-P1 지정한 값은 그대로 유지된다")
	void explicitValuesAreKept() {
		LlmProperties properties = new LlmProperties("http://127.0.0.1:1", "m", Duration.ofMillis(300),
				Duration.ofSeconds(5), "-1");

		assertThat(properties.baseUrl()).isEqualTo("http://127.0.0.1:1");
		assertThat(properties.model()).isEqualTo("m");
		assertThat(properties.connectTimeout()).isEqualTo(Duration.ofMillis(300));
		assertThat(properties.readTimeout()).isEqualTo(Duration.ofSeconds(5));
		assertThat(properties.keepAlive()).isEqualTo("-1");
	}

	static Stream<Arguments> invalidValues() {
		Duration negative = Duration.ofSeconds(-1);
		return Stream.of(
				arguments("app.llm.base-url", (Supplier<LlmProperties>) () -> new LlmProperties(" ", null, null, null,
						null)),
				arguments("app.llm.model", (Supplier<LlmProperties>) () -> new LlmProperties(null, "", null, null,
						null)),
				arguments("app.llm.keep-alive", (Supplier<LlmProperties>) () -> new LlmProperties(null, null, null,
						null, "  ")),
				arguments("app.llm.connect-timeout", (Supplier<LlmProperties>) () -> new LlmProperties(null, null,
						Duration.ZERO, null, null)),
				arguments("app.llm.connect-timeout", (Supplier<LlmProperties>) () -> new LlmProperties(null, null,
						negative, null, null)),
				arguments("app.llm.read-timeout", (Supplier<LlmProperties>) () -> new LlmProperties(null, null, null,
						Duration.ZERO, null)),
				arguments("app.llm.read-timeout", (Supplier<LlmProperties>) () -> new LlmProperties(null, null, null,
						negative, null)),
				arguments("app.llm.story-read-timeout", (Supplier<LlmProperties>) () -> new LlmProperties(null, null,
						null, null, null, Duration.ZERO)),
				arguments("app.llm.story-read-timeout", (Supplier<LlmProperties>) () -> new LlmProperties(null, null,
						null, null, null, negative)));
	}

	@Test
	@DisplayName("AC-ST-E4 storyReadTimeout 기본값 50초: defaults()·기존 5인자 생성자 모두, 지정 값은 유지")
	void storyReadTimeoutDefaults() {
		assertThat(LlmProperties.defaults().storyReadTimeout()).isEqualTo(Duration.ofSeconds(50));
		assertThat(new LlmProperties("http://127.0.0.1:1", "m", Duration.ofMillis(300), Duration.ofSeconds(5), "-1")
				.storyReadTimeout()).isEqualTo(Duration.ofSeconds(50));
		assertThat(new LlmProperties(null, null, null, null, null, Duration.ofSeconds(20)).storyReadTimeout())
				.isEqualTo(Duration.ofSeconds(20));
	}

	@ParameterizedTest(name = "AC-EX-P2 잘못된 {0} → IllegalArgumentException(메시지에 키)")
	@MethodSource("invalidValues")
	void invalidValuesAreRejected(String key, Supplier<LlmProperties> construction) {
		assertThatThrownBy(construction::get).isInstanceOf(IllegalArgumentException.class).hasMessageContaining(key);
	}
}
