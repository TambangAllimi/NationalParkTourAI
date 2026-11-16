package com.npjourney.pipeline.llm;

import static org.assertj.core.api.Assertions.assertThat;

import java.net.ServerSocket;
import java.time.Duration;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("LlmWarmup — 서버 기동 직후 모델을 미리 올려 첫 호출 타임아웃을 막는다")
class LlmWarmupTest {

	private static LlmProperties propertiesFor(String baseUrl) {
		return new LlmProperties(baseUrl, LlmFixtures.MODEL, Duration.ofSeconds(2), Duration.ofSeconds(15), "30m");
	}

	@Test
	@DisplayName("preload: 프롬프트 없이 model·keep_alive 만 담아 POST /api/generate 를 1번 보내고 성공을 돌려준다")
	void preloadSendsModelOnlyGenerateRequest() throws Exception {
		try (OllamaStubServer stub = OllamaStubServer.start()) {
			stub.reply(200, "{\"model\":\"" + LlmFixtures.MODEL + "\",\"response\":\"\",\"done\":true}");

			boolean loaded = new LlmWarmup(propertiesFor(stub.baseUrl())).preload();

			assertThat(loaded).isTrue();
			assertThat(stub.requests()).singleElement().satisfies(request -> {
				assertThat(request.method()).isEqualTo("POST");
				assertThat(request.path()).isEqualTo("/api/generate");
				assertThat(request.body()).contains("\"model\":\"" + LlmFixtures.MODEL + "\"")
						.contains("\"keep_alive\":\"30m\"").doesNotContain("prompt");
			});
		}
	}

	@Test
	@DisplayName("preload: Ollama 가 오류 응답이면 false, 예외를 던지지 않는다")
	void preloadReturnsFalseOnErrorStatus() throws Exception {
		try (OllamaStubServer stub = OllamaStubServer.start()) {
			stub.reply(500, "{\"error\":\"model not found\"}");

			assertThat(new LlmWarmup(propertiesFor(stub.baseUrl())).preload()).isFalse();
		}
	}

	@Test
	@DisplayName("preload: Ollama 가 꺼져 있으면 false, 예외를 던지지 않는다")
	void preloadReturnsFalseWhenOllamaIsDown() throws Exception {
		int closedPort;
		try (ServerSocket socket = new ServerSocket(0)) {
			closedPort = socket.getLocalPort();
		}

		assertThat(new LlmWarmup(propertiesFor("http://127.0.0.1:" + closedPort)).preload()).isFalse();
	}
}
