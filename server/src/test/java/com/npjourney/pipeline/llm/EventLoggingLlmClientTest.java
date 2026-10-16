package com.npjourney.pipeline.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.orchestration.LogCapture;
import com.npjourney.record.entity.EventLog;
import com.npjourney.record.repository.EventLogRepository;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import tools.jackson.databind.JsonNode;

/** llm_call 이벤트 데코레이터(AC-EX-G1~G4). delegate·EventLogRepository 는 mock 이다. */
@ExtendWith(MockitoExtension.class)
@DisplayName("EventLoggingLlmClient llm_call 기록")
class EventLoggingLlmClientTest {

	private static final String SYSTEM = "system prompt";
	private static final String USER = "user prompt";

	@Mock
	private LlmClient delegate;

	@Mock
	private EventLogRepository eventLogRepository;

	private EventLoggingLlmClient client;

	@BeforeEach
	void setUp() {
		client = new EventLoggingLlmClient(delegate, eventLogRepository, LlmFixtures.MODEL);
	}

	private EventLog savedEvent() {
		ArgumentCaptor<EventLog> captor = ArgumentCaptor.forClass(EventLog.class);
		verify(eventLogRepository, times(1)).save(captor.capture());
		return captor.getValue();
	}

	private static List<ILoggingEvent> warnings(LogCapture logs) {
		return logs.events().stream().filter(event -> event.getLevel() == Level.WARN).toList();
	}

	@Test
	@DisplayName("AC-EX-G1 성공: 결과 그대로, llm_call 1행(식별자 null), payload 4키 step=A·latencyMs≥0·model·success=true")
	void recordsSuccessfulCall() {
		given(delegate.complete(LlmStep.CONDITION_EXTRACTION, SYSTEM, USER)).willReturn("{}");

		String result = client.complete(LlmStep.CONDITION_EXTRACTION, SYSTEM, USER);

		assertThat(result).isEqualTo("{}");
		EventLog event = savedEvent();
		assertThat(event.getEventType()).isEqualTo("llm_call").isEqualTo(EventLoggingLlmClient.EVENT_TYPE);
		assertThat(event.getUserId()).isNull();
		assertThat(event.getSessionId()).isNull();
		assertThat(event.getJourneyId()).isNull();
		JsonNode payload = LlmFixtures.json(event.getPayload());
		assertThat(payload.propertyNames()).containsExactlyInAnyOrder("step", "latencyMs", "model", "success");
		assertThat(payload.get("step").stringValue()).isEqualTo("A");
		assertThat(payload.get("latencyMs").isIntegralNumber()).isTrue();
		assertThat(payload.get("latencyMs").longValue()).isGreaterThanOrEqualTo(0L);
		assertThat(payload.get("model").stringValue()).isEqualTo(LlmFixtures.MODEL);
		assertThat(payload.get("success").isBoolean()).isTrue();
		assertThat(payload.get("success").booleanValue()).isTrue();
	}

	@Test
	@DisplayName("AC-EX-G2 실패: 같은 예외 인스턴스를 던지고 llm_call 1행 step=A-replan·success=false")
	void recordsFailedCall() {
		BusinessException failure = new BusinessException(ErrorCode.LLM_CALL_FAILED);
		given(delegate.complete(LlmStep.REPLAN_INTERPRETATION, SYSTEM, USER)).willThrow(failure);

		assertThatThrownBy(() -> client.complete(LlmStep.REPLAN_INTERPRETATION, SYSTEM, USER)).isSameAs(failure);

		JsonNode payload = LlmFixtures.json(savedEvent().getPayload());
		assertThat(payload.propertyNames()).containsExactlyInAnyOrder("step", "latencyMs", "model", "success");
		assertThat(payload.get("step").stringValue()).isEqualTo("A-replan");
		assertThat(payload.get("success").booleanValue()).isFalse();
	}

	@Test
	@DisplayName("AC-EX-G3 저장 실패(성공 경로): 결과를 그대로 돌려주고 WARN 1줄에 예외 클래스 이름")
	void saveFailureDoesNotBreakSuccess() {
		given(delegate.complete(LlmStep.CONDITION_EXTRACTION, SYSTEM, USER)).willReturn("{}");
		given(eventLogRepository.save(any(EventLog.class)))
				.willThrow(new DataAccessResourceFailureException("db down"));

		try (LogCapture logs = LogCapture.root()) {
			assertThat(client.complete(LlmStep.CONDITION_EXTRACTION, SYSTEM, USER)).isEqualTo("{}");

			assertThat(warnings(logs)).singleElement().satisfies(event -> assertThat(event.getFormattedMessage())
					.contains("DataAccessResourceFailureException"));
		}
	}

	@Test
	@DisplayName("AC-EX-G3 저장 실패(실패 경로): 원래 BusinessException 인스턴스를 던지고 WARN 1줄에 예외 클래스 이름")
	void saveFailureDoesNotReplaceOriginalException() {
		BusinessException failure = new BusinessException(ErrorCode.LLM_CALL_FAILED);
		given(delegate.complete(LlmStep.CONDITION_EXTRACTION, SYSTEM, USER)).willThrow(failure);
		given(eventLogRepository.save(any(EventLog.class)))
				.willThrow(new DataAccessResourceFailureException("db down"));

		try (LogCapture logs = LogCapture.root()) {
			assertThatThrownBy(() -> client.complete(LlmStep.CONDITION_EXTRACTION, SYSTEM, USER)).isSameAs(failure);

			assertThat(warnings(logs)).singleElement().satisfies(event -> assertThat(event.getFormattedMessage())
					.contains("DataAccessResourceFailureException"));
		}
	}

	@Test
	@DisplayName("AC-EX-G4 프롬프트에 개인 정보가 있어도 payload 에는 텍스트가 없다")
	void payloadHasNoText() {
		given(delegate.complete(LlmStep.CONDITION_EXTRACTION, "부모님", LlmFixtures.SAMPLE_TEXT))
				.willReturn(LlmFixtures.FULL_RESPONSE);

		client.complete(LlmStep.CONDITION_EXTRACTION, "부모님", LlmFixtures.SAMPLE_TEXT);

		assertThat(savedEvent().getPayload()).doesNotContain("부모님").doesNotContain(LlmFixtures.SAMPLE_TEXT)
				.doesNotContain("내장산");
	}
}
