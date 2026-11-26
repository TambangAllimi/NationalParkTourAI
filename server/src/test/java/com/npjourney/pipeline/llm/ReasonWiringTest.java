package com.npjourney.pipeline.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.npjourney.pipeline.dto.ReasonResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.record.entity.EventLog;
import com.npjourney.record.repository.EventLogRepository;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.time.Clock;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.ai.ollama.OllamaChatModel;
import tools.jackson.databind.JsonNode;

/**
 * Step E HTTP 연동·llm_call 기록(AC-RE-E1~E3). JDK HttpServer 스텁(OllamaStubServer)이 /api/chat 을 흉내 내고
 * 실제 LlmConfig.ollamaChatModel + SpringAiLlmClient + EventLoggingLlmClient 조립을 쓴다. 실제 Ollama 를 부르지 않는다.
 * E2 는 NAEJANG·DEOKYU 12슬롯 요청 본문을 build/llm-samples/reason/*.json 으로 남긴다(Handoff 8.6 S7 입력).
 */
@DisplayName("Step E Ollama HTTP 연동·llm_call 기록 (JDK HttpServer 스텁)")
class ReasonWiringTest {

	private static final Path SAMPLE_DIR = Path.of("build/llm-samples/reason");
	private static final String CHAT_PATH = "/api/chat";
	private static final Duration CALLER_TIMEOUT = Duration.ofSeconds(30);
	private static final int SAVES_BEFORE_SERVER_ERROR = 2;

	private OllamaStubServer stub;
	private EventLogRepository eventLogRepository;

	@BeforeEach
	void startStub() throws IOException {
		stub = OllamaStubServer.start();
		stub.replyContent("{\"reason\":\"" + ReasonFixtures.NEUTRAL_REASON + "\"}");
		eventLogRepository = mock(EventLogRepository.class);
	}

	@AfterEach
	void stopStub() {
		stub.close();
	}

	private ReasonGenerationService serviceForStub() {
		LlmProperties properties = new LlmProperties(stub.baseUrl(), null, null, null, null);
		OllamaChatModel chatModel = new LlmConfig().ollamaChatModel(properties);
		LlmClient client = new EventLoggingLlmClient(new SpringAiLlmClient(chatModel, properties), eventLogRepository,
				properties.model());
		return new ReasonGenerationService(client, properties, Clock.systemUTC(), CALLER_TIMEOUT);
	}

	private static List<Integer> seqNos(List<ReasonResultDto> results) {
		return results.stream().map(ReasonResultDto::seqNo).toList();
	}

	private List<JsonNode> savedPayloads(int expectedSaves) {
		ArgumentCaptor<EventLog> captor = ArgumentCaptor.forClass(EventLog.class);
		verify(eventLogRepository, times(expectedSaves)).save(captor.capture());
		return captor.getAllValues().stream().map(event -> LlmFixtures.json(event.getPayload())).toList();
	}

	/** 요청 본문 공통 필드와 [system, user] 메시지를 확인한다. */
	private static void assertReasonRequest(JsonNode body, String expectedUserPrompt) {
		assertThat(body.get("model").stringValue()).isEqualTo(LlmFixtures.MODEL);
		assertThat(body.get("stream").isBoolean()).isTrue();
		assertThat(body.get("stream").booleanValue()).isFalse();
		assertThat(body.get("format").stringValue()).isEqualTo("json");
		assertThat(body.get("keep_alive").stringValue()).isEqualTo("30m");
		assertThat(body.get("options").get("temperature").doubleValue()).isEqualTo(0.0);
		assertThat(body.get("options").get("num_predict").intValue()).isEqualTo(128);
		JsonNode messages = body.get("messages");
		assertThat(messages.size()).isEqualTo(2);
		assertThat(messages.get(0).get("role").stringValue()).isEqualTo("system");
		assertThat(messages.get(0).get("content").stringValue()).isEqualTo(ReasonFixtures.SYSTEM_PROMPT_TEXT);
		assertThat(messages.get(1).get("role").stringValue()).isEqualTo("user");
		assertThat(messages.get(1).get("content").stringValue()).isEqualTo(expectedUserPrompt);
	}

	/** 슬롯마다 요청 1건(POST /api/chat)을 확인하고 build/llm-samples/reason/{권역}-{seqNo}.json 으로 저장한다. */
	private void assertAndWriteRequests(String region, TimelineDto timeline) throws IOException {
		List<OllamaStubServer.RecordedRequest> requests = stub.requests();
		assertThat(requests).hasSize(timeline.slots().size());
		Files.createDirectories(SAMPLE_DIR);
		for (int index = 0; index < requests.size(); index++) {
			OllamaStubServer.RecordedRequest request = requests.get(index);
			assertThat(request.method()).isEqualTo("POST");
			assertThat(request.path()).isEqualTo(CHAT_PATH);
			assertReasonRequest(LlmFixtures.json(request.body()),
					ReasonPrompts.userPrompt(timeline.slots(), index, null));
			Path sample = SAMPLE_DIR.resolve(region + "-" + timeline.slots().get(index).seqNo() + ".json");
			Files.writeString(sample, request.body(), StandardCharsets.UTF_8);
			assertThat(sample).exists();
		}
	}

	// ---- E1

	@Test
	@DisplayName("AC-RE-E1 LlmStep.REASON_GENERATION: eventValue \"E\", maxOutputTokens 128, 기존 두 값 불변")
	void reasonGenerationStepConstants() {
		assertThat(LlmStep.REASON_GENERATION.eventValue()).isEqualTo("E");
		assertThat(LlmStep.REASON_GENERATION.maxOutputTokens()).isEqualTo(128);
		assertThat(LlmStep.values()).containsExactly(LlmStep.CONDITION_EXTRACTION, LlmStep.REPLAN_INTERPRETATION,
				LlmStep.REASON_GENERATION, LlmStep.STORY_GENERATION);
		assertThat(LlmStep.CONDITION_EXTRACTION.eventValue()).isEqualTo("A");
		assertThat(LlmStep.CONDITION_EXTRACTION.maxOutputTokens()).isEqualTo(256);
		assertThat(LlmStep.REPLAN_INTERPRETATION.eventValue()).isEqualTo("A-replan");
		assertThat(LlmStep.REPLAN_INTERPRETATION.maxOutputTokens()).isEqualTo(64);
	}

	// ---- E2

	@Test
	@DisplayName("AC-RE-E2 NAEJANG → 결과 5개, POST /api/chat 5건(format json·stream false·keep_alive 30m·temperature 0·num_predict 128·[SYSTEM_PROMPT, 슬롯 userPrompt]), 샘플 저장")
	void naejangRequestBodies() throws IOException {
		List<ReasonResultDto> results = serviceForStub().generate(ReasonFixtures.NAEJANG, List.of());

		assertThat(seqNos(results)).containsExactly(1, 2, 3, 4, 5);
		assertThat(results).allSatisfy(
				result -> assertThat(result.reason()).isEqualTo(ReasonFixtures.NEUTRAL_REASON));
		assertAndWriteRequests("naejang", ReasonFixtures.NAEJANG);
	}

	@Test
	@DisplayName("AC-RE-E2 DEOKYU → 결과 7개, POST /api/chat 7건, 샘플 저장(S7 입력 12건 완성)")
	void deokyuRequestBodies() throws IOException {
		List<ReasonResultDto> results = serviceForStub().generate(ReasonFixtures.DEOKYU, List.of());

		assertThat(seqNos(results)).containsExactly(1, 2, 3, 4, 5, 6, 7);
		assertAndWriteRequests("deokyu", ReasonFixtures.DEOKYU);
	}

	// ---- E3

	@Test
	@DisplayName("AC-RE-E3 NAEJANG → EventLogRepository.save 5회, payload step=E·success=true·키 4개")
	void llmCallRowPerSlot() {
		serviceForStub().generate(ReasonFixtures.NAEJANG, List.of());

		assertThat(savedPayloads(5)).allSatisfy(payload -> {
			assertThat(payload.get("step").stringValue()).isEqualTo("E");
			assertThat(payload.get("success").booleanValue()).isTrue();
			assertThat(payload.get("model").stringValue()).isEqualTo(LlmFixtures.MODEL);
			assertThat(payload.get("latencyMs").isNumber()).isTrue();
			assertThat(payload.propertyNames()).containsExactlyInAnyOrder("step", "latencyMs", "model", "success");
		});
	}

	@Test
	@DisplayName("AC-RE-E3 3번 슬롯에서 HTTP 500 → save 3회(마지막 success=false), seqNo [1,2], 요청 3건(재시도 없음)")
	void serverErrorStopsAndRecordsFailure() {
		AtomicInteger saves = new AtomicInteger();
		given(eventLogRepository.save(any(EventLog.class))).willAnswer(invocation -> {
			if (saves.incrementAndGet() == SAVES_BEFORE_SERVER_ERROR) {
				stub.reply(500, "{\"error\":\"internal\"}");
			}
			return invocation.getArgument(0);
		});

		List<ReasonResultDto> results = serviceForStub().generate(ReasonFixtures.NAEJANG, List.of());

		assertThat(seqNos(results)).containsExactly(1, 2);
		assertThat(stub.requestCount()).isEqualTo(3);
		List<JsonNode> payloads = savedPayloads(3);
		assertThat(payloads).extracting(payload -> payload.get("success").booleanValue())
				.containsExactly(true, true, false);
		assertThat(payloads).allSatisfy(payload -> assertThat(payload.get("step").stringValue()).isEqualTo("E"));
	}
}
