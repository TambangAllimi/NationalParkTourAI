package com.npjourney.pipeline.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;

import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import java.io.IOException;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Duration;
import java.util.List;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.ollama.OllamaChatModel;
import tools.jackson.databind.JsonNode;

/**
 * HTTP 연동(AC-EX-F1~F5). JDK HttpServer 스텁이 Ollama /api/chat 을 흉내 내고, 실제 LlmConfig.ollamaChatModel 조립을 쓴다.
 * 실제 Ollama·EXAONE 을 부르지 않는다. F1 은 요청 본문을 build/llm-samples/*.json 으로 남긴다(Handoff 8.6 수동 실측 입력).
 */
@DisplayName("Ollama HTTP 연동 (JDK HttpServer 스텁)")
class OllamaWiringTest {

	private static final Path SAMPLE_DIR = Path.of("build/llm-samples");
	private static final String CHAT_PATH = "/api/chat";
	private static final long NO_RETRY_BOUND_MILLIS = 1_500;
	private static final long READ_TIMEOUT_BOUND_MILLIS = 2_000;
	private static final Duration SHORT_READ_TIMEOUT = Duration.ofMillis(300);
	private static final Duration SLOW_RESPONSE = Duration.ofSeconds(3);

	private OllamaStubServer stub;

	@BeforeEach
	void startStub() throws IOException {
		stub = OllamaStubServer.start();
	}

	@AfterEach
	void stopStub() {
		stub.close();
	}

	private static LlmProperties props(String baseUrl, Duration readTimeout) {
		return new LlmProperties(baseUrl, null, null, readTimeout, null);
	}

	private static ConditionExtractionService serviceFor(LlmProperties properties) {
		OllamaChatModel chatModel = new LlmConfig().ollamaChatModel(properties);
		return new ConditionExtractionService(new SpringAiLlmClient(chatModel, properties));
	}

	private ConditionExtractionService serviceForStub() {
		return serviceFor(props(stub.baseUrl(), null));
	}

	private static void assertLlmCallFailed(Throwable thrown) {
		assertThat(thrown).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.LLM_CALL_FAILED));
	}

	private static long millisSince(long startNanos) {
		return Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
	}

	/** 스텁이 받은 유일한 요청이 POST /api/chat 인지 확인하고 본문을 돌려준다. */
	private String singleChatRequestBody() {
		assertThat(stub.requests()).hasSize(1);
		OllamaStubServer.RecordedRequest request = stub.requests().get(0);
		assertThat(request.method()).isEqualTo("POST");
		assertThat(request.path()).isEqualTo(CHAT_PATH);
		return request.body();
	}

	private static void assertCommonRequestFields(JsonNode body, int numPredict) {
		assertThat(body.get("model").stringValue()).isEqualTo(LlmFixtures.MODEL);
		assertThat(body.get("stream").isBoolean()).isTrue();
		assertThat(body.get("stream").booleanValue()).isFalse();
		assertThat(body.get("format").stringValue()).isEqualTo("json");
		assertThat(body.get("keep_alive").stringValue()).isEqualTo("30m");
		assertThat(body.get("options").get("temperature").doubleValue()).isEqualTo(0.0);
		assertThat(body.get("options").get("num_predict").intValue()).isEqualTo(numPredict);
	}

	private static void assertMessages(JsonNode body, String system, String user) {
		JsonNode messages = body.get("messages");
		assertThat(messages.size()).isEqualTo(2);
		assertThat(messages.get(0).get("role").stringValue()).isEqualTo("system");
		assertThat(messages.get(0).get("content").stringValue()).isEqualTo(system);
		assertThat(messages.get(1).get("role").stringValue()).isEqualTo("user");
		assertThat(messages.get(1).get("content").stringValue()).isEqualTo(user);
	}

	private static void writeSample(String fileName, String body) throws IOException {
		Files.createDirectories(SAMPLE_DIR);
		Files.writeString(SAMPLE_DIR.resolve(fileName), body, StandardCharsets.UTF_8);
	}

	// ---- 스텁 자체 검증(가정 7.3 A10): 스텁 응답 형식을 Spring AI 가 그대로 해석한다

	@Test
	@DisplayName("스텁 검증: LlmConfig 의 OllamaChatModel 이 스텁 응답 content 를 그대로 읽는다(가정 A10)")
	void stubResponseIsReadableBySpringAi() {
		stub.replyContent(LlmFixtures.FULL_RESPONSE);
		OllamaChatModel chatModel = new LlmConfig().ollamaChatModel(props(stub.baseUrl(), null));

		ChatResponse response = chatModel.call(new Prompt("ping"));

		assertThat(response.getResult().getOutput().getText()).isEqualTo(LlmFixtures.FULL_RESPONSE);
		assertThat(stub.requests()).singleElement()
				.satisfies(request -> assertThat(request.path()).isEqualTo(CHAT_PATH));
	}

	// ---- F1

	@Test
	@DisplayName("AC-EX-F1 Step A 요청 본문: model·stream=false·format=json·keep_alive·temperature 0·num_predict 256·[system, user]")
	void conditionExtractionRequestBody() throws IOException {
		stub.replyContent(LlmFixtures.FULL_RESPONSE);

		ExtractedConditionDto result = serviceForStub().extract(LlmFixtures.SAMPLE_TEXT, null);

		assertThat(result).isEqualTo(LlmFixtures.FULL_DTO);
		String rawBody = singleChatRequestBody();
		JsonNode body = LlmFixtures.json(rawBody);
		assertCommonRequestFields(body, LlmStep.CONDITION_EXTRACTION.maxOutputTokens());
		assertMessages(body, LlmFixtures.CONDITION_SYSTEM_PROMPT_TEXT, LlmFixtures.SAMPLE_TEXT);
		writeSample("condition-extraction.json", rawBody);
		assertThat(SAMPLE_DIR.resolve("condition-extraction.json")).exists();
	}

	@Test
	@DisplayName("AC-EX-F1 Step A-prime 요청 본문: num_predict 64, REPLAN_SYSTEM_PROMPT, 응답 → [REDUCE_WALK]")
	void replanInterpretationRequestBody() throws IOException {
		stub.replyContent("{\"reasons\":[\"REDUCE_WALK\"]}");

		List<ReplanReason> result = serviceForStub().interpretReplan(LlmFixtures.REPLAN_TEXT);

		assertThat(result).containsExactly(ReplanReason.REDUCE_WALK);
		String rawBody = singleChatRequestBody();
		JsonNode body = LlmFixtures.json(rawBody);
		assertCommonRequestFields(body, LlmStep.REPLAN_INTERPRETATION.maxOutputTokens());
		assertMessages(body, LlmFixtures.REPLAN_SYSTEM_PROMPT_TEXT, LlmFixtures.REPLAN_TEXT);
		writeSample("replan-interpretation.json", rawBody);
		assertThat(SAMPLE_DIR.resolve("replan-interpretation.json")).exists();
	}

	// ---- F2

	@Test
	@DisplayName("AC-EX-F2 HTTP 500 → LLM_CALL_FAILED, 요청 정확히 1회(재시도 없음), 1.5초 미만")
	void serverErrorIsNotRetried() {
		stub.reply(500, "{\"error\":\"internal\"}");
		ConditionExtractionService service = serviceForStub();

		long start = System.nanoTime();
		Throwable thrown = catchThrowable(() -> service.extract(LlmFixtures.SAMPLE_TEXT, null));
		long elapsed = millisSince(start);

		assertLlmCallFailed(thrown);
		assertThat(stub.requestCount()).isEqualTo(1);
		assertThat(elapsed).isLessThan(NO_RETRY_BOUND_MILLIS);
	}

	// ---- F3

	@Test
	@DisplayName("AC-EX-F3 응답 3초 지연 + readTimeout 0.3초 → LLM_CALL_FAILED, 2초 미만, 요청 1회")
	void readTimeoutFailsFast() {
		stub.delay(SLOW_RESPONSE);
		stub.replyContent(LlmFixtures.FULL_RESPONSE);
		ConditionExtractionService service = serviceFor(props(stub.baseUrl(), SHORT_READ_TIMEOUT));

		long start = System.nanoTime();
		Throwable thrown = catchThrowable(() -> service.extract(LlmFixtures.SAMPLE_TEXT, null));
		long elapsed = millisSince(start);

		assertLlmCallFailed(thrown);
		assertThat(elapsed).isLessThan(READ_TIMEOUT_BOUND_MILLIS);
		assertThat(stub.requestCount()).isEqualTo(1);
	}

	// ---- F4

	@Test
	@DisplayName("AC-EX-F4 닫힌 포트로 연결 실패 → LLM_CALL_FAILED, 1.5초 미만")
	void connectionRefusedFailsFast() throws IOException {
		int closedPort;
		try (ServerSocket socket = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
			closedPort = socket.getLocalPort();
		}
		ConditionExtractionService service = serviceFor(props("http://127.0.0.1:" + closedPort, null));

		long start = System.nanoTime();
		Throwable thrown = catchThrowable(() -> service.extract(LlmFixtures.SAMPLE_TEXT, null));
		long elapsed = millisSince(start);

		assertLlmCallFailed(thrown);
		assertThat(elapsed).isLessThan(NO_RETRY_BOUND_MILLIS);
	}

	// ---- F5

	@Test
	@DisplayName("AC-EX-F5 모델 없음 404 → LLM_CALL_FAILED, 요청 1회")
	void modelNotFoundFails() {
		stub.reply(404, "{\"error\":\"model 'x' not found\"}");
		ConditionExtractionService service = serviceForStub();

		assertLlmCallFailed(catchThrowable(() -> service.extract(LlmFixtures.SAMPLE_TEXT, null)));
		assertThat(stub.requestCount()).isEqualTo(1);
	}
}
