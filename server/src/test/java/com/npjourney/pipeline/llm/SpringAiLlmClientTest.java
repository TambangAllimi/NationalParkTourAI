package com.npjourney.pipeline.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.junit.jupiter.params.provider.Arguments.arguments;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.orchestration.LogCapture;
import java.util.List;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.ai.chat.messages.Message;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.ai.retry.NonTransientAiException;
import org.springframework.ai.retry.TransientAiException;
import org.springframework.web.client.ResourceAccessException;

/** Spring AI 어댑터(AC-EX-E1~E4, L2). ChatModel 은 mock 이다. */
@ExtendWith(MockitoExtension.class)
@DisplayName("SpringAiLlmClient 요청 조립·예외 변환")
class SpringAiLlmClientTest {

	private static final String SYSTEM = "system prompt";
	private static final String USER = "user prompt";
	private static final String SECRET_MESSAGE = "SECRET-PROMPT 부모님";

	@Mock
	private ChatModel chatModel;

	private SpringAiLlmClient client;

	@BeforeEach
	void setUp() {
		client = new SpringAiLlmClient(chatModel, LlmProperties.defaults());
	}

	private static void assertLlmCallFailedWithDefaultMessage(Throwable thrown) {
		assertThat(thrown).isInstanceOfSatisfying(BusinessException.class, e -> {
			assertThat(e.errorCode()).isEqualTo(ErrorCode.LLM_CALL_FAILED);
			assertThat(e.getMessage()).isEqualTo(ErrorCode.LLM_CALL_FAILED.defaultMessage());
		});
	}

	// ---- E1

	@ParameterizedTest(name = "AC-EX-E1 {0}: [System, User] 메시지와 Ollama 옵션(model·0.0·json·30m·num_predict)")
	@EnumSource(LlmStep.class)
	void assemblesPromptAndOptions(LlmStep step) {
		given(chatModel.call(any(Prompt.class))).willReturn(LlmFixtures.chatResponse("{\"ok\":true}"));

		String text = client.complete(step, SYSTEM, USER);

		ArgumentCaptor<Prompt> captor = ArgumentCaptor.forClass(Prompt.class);
		verify(chatModel, times(1)).call(captor.capture());
		Prompt prompt = captor.getValue();
		List<Message> messages = prompt.getInstructions();
		assertThat(text).isEqualTo("{\"ok\":true}");
		assertThat(messages).hasSize(2);
		assertThat(messages.get(0)).isInstanceOf(SystemMessage.class);
		assertThat(messages.get(0).getText()).isEqualTo(SYSTEM);
		assertThat(messages.get(1)).isInstanceOf(UserMessage.class);
		assertThat(messages.get(1).getText()).isEqualTo(USER);
		assertThat(prompt.getOptions()).isInstanceOfSatisfying(OllamaChatOptions.class, options -> {
			assertThat(options.getModel()).isEqualTo(LlmFixtures.MODEL);
			assertThat(options.getTemperature()).isEqualTo(0.0);
			assertThat(options.getFormat()).isEqualTo("json");
			assertThat(options.getKeepAlive()).isEqualTo("30m");
			assertThat(options.getNumPredict()).isEqualTo(step.maxOutputTokens());
		});
	}

	@Test
	@DisplayName("AC-EX-E1 출력 토큰 상한은 Step A 256, Step A-prime 64 이고 상수는 0.0·\"json\"")
	void stepLimitsAndConstants() {
		assertThat(LlmStep.CONDITION_EXTRACTION.maxOutputTokens()).isEqualTo(256);
		assertThat(LlmStep.REPLAN_INTERPRETATION.maxOutputTokens()).isEqualTo(64);
		assertThat(LlmStep.CONDITION_EXTRACTION.eventValue()).isEqualTo("A");
		assertThat(LlmStep.REPLAN_INTERPRETATION.eventValue()).isEqualTo("A-replan");
		assertThat(SpringAiLlmClient.TEMPERATURE).isEqualTo(0.0);
		assertThat(SpringAiLlmClient.JSON_FORMAT).isEqualTo("json");
	}

	// ---- E2

	static Stream<Arguments> callFailures() {
		return Stream.of(
				arguments("ResourceAccessException", (Supplier<RuntimeException>) () -> new ResourceAccessException(
						SECRET_MESSAGE)),
				arguments("NonTransientAiException", (Supplier<RuntimeException>) () -> new NonTransientAiException(
						SECRET_MESSAGE)),
				arguments("TransientAiException", (Supplier<RuntimeException>) () -> new TransientAiException(
						SECRET_MESSAGE)),
				arguments("IllegalStateException", (Supplier<RuntimeException>) () -> new IllegalStateException(
						SECRET_MESSAGE)));
	}

	@ParameterizedTest(name = "AC-EX-E2 {0} → LLM_CALL_FAILED(기본 메시지), call 1회")
	@MethodSource("callFailures")
	void convertsCallFailures(String name, Supplier<RuntimeException> failure) {
		given(chatModel.call(any(Prompt.class))).willThrow(failure.get());

		Throwable thrown = catchThrowable(() -> client.complete(LlmStep.CONDITION_EXTRACTION, SYSTEM, USER));

		assertLlmCallFailedWithDefaultMessage(thrown);
		assertThat(thrown.getMessage()).doesNotContain("SECRET-PROMPT");
		verify(chatModel, times(1)).call(any(Prompt.class));
	}

	// ---- E3

	static Stream<Arguments> emptyResponses() {
		return Stream.of(
				arguments("응답 null", null),
				arguments("결과 없음", new ChatResponse(List.of())),
				arguments("텍스트 null", LlmFixtures.chatResponse(null)),
				arguments("텍스트 빈 문자열", LlmFixtures.chatResponse("")),
				arguments("텍스트 공백", LlmFixtures.chatResponse("  ")));
	}

	@ParameterizedTest(name = "AC-EX-E3 {0} → LLM_CALL_FAILED")
	@MethodSource("emptyResponses")
	void emptyResponseFails(String name, ChatResponse response) {
		given(chatModel.call(any(Prompt.class))).willReturn(response);

		assertLlmCallFailedWithDefaultMessage(
				catchThrowable(() -> client.complete(LlmStep.CONDITION_EXTRACTION, SYSTEM, USER)));
	}

	// ---- E4

	@Test
	@DisplayName("AC-EX-E4 Error(AssertionError) 는 변환하지 않고 그대로 전파한다")
	void errorIsNotConverted() {
		AssertionError error = new AssertionError("boom");
		given(chatModel.call(any(Prompt.class))).willThrow(error);

		assertThatThrownBy(() -> client.complete(LlmStep.CONDITION_EXTRACTION, SYSTEM, USER)).isSameAs(error);
	}

	// ---- L2

	@Test
	@DisplayName("AC-EX-L2 호출 실패 WARN 1줄: llm.call.failed·step=A·예외 클래스 이름만, 메시지·throwable 없음")
	void failureLogHasClassNameOnly() {
		given(chatModel.call(any(Prompt.class))).willThrow(new RuntimeException(SECRET_MESSAGE));

		try (LogCapture logs = LogCapture.root()) {
			catchThrowable(() -> client.complete(LlmStep.CONDITION_EXTRACTION, SYSTEM, USER));

			List<ILoggingEvent> failures = logs.eventsContaining("llm.call.failed");
			assertThat(failures).hasSize(1);
			ILoggingEvent event = failures.get(0);
			assertThat(event.getLevel()).isEqualTo(Level.WARN);
			assertThat(event.getFormattedMessage()).contains("step=A").doesNotContain("step=A-replan")
					.contains("RuntimeException");
			assertThat(event.getThrowableProxy()).isNull();
			assertThat(logs.fullTexts()).allSatisfy(text -> assertThat(text).doesNotContain("SECRET-PROMPT")
					.doesNotContain("부모님"));
		}
	}
}
