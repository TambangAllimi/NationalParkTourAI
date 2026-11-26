package com.npjourney.journey.event;

import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.JOURNEY_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.SESSION_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.USER_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.npjourney.journey.service.JourneyCreatedEvent;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.journey.service.ReasonFailureCause;
import com.npjourney.pipeline.orchestration.LogCapture;
import com.npjourney.pipeline.orchestration.OrchestrationFixtures;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.core.task.TaskRejectedException;

/** 리스너(AC-JR-A16, A17): 제출만 하고 어떤 예외도 밖으로 던지지 않는다. 러너·서비스는 Mockito mock 이다. */
@DisplayName("JourneyCreatedEventListener (Spring 없음: ReasonGenerationRunner·JourneyService mock)")
class JourneyCreatedEventListenerTest {

	private static final String SECRET_MESSAGE = "큐-가득-비밀-77b1";

	private ReasonGenerationRunner runner;
	private JourneyService journeyService;
	private JourneyCreatedEventListener listener;
	private JourneyCreatedEvent event;

	@BeforeEach
	void setUp() {
		runner = mock(ReasonGenerationRunner.class);
		journeyService = mock(JourneyService.class);
		listener = new JourneyCreatedEventListener(runner, journeyService);
		event = new JourneyCreatedEvent(JOURNEY_ID, USER_ID, SESSION_ID, OrchestrationFixtures.contractLikeResponse());
	}

	@Test
	@DisplayName("AC-JR-A17 정상: runner.run(event) 를 1회 호출(제출)하고 JourneyService 에는 접근하지 않는다")
	void submitsEventToRunner() {
		listener.onJourneyCreated(event);

		verify(runner).run(event);
		verifyNoInteractions(journeyService);
	}

	static Stream<Arguments> submissionFailures() {
		return Stream.of(
				Arguments.of("TaskRejectedException(큐 가득)", new TaskRejectedException(SECRET_MESSAGE)),
				Arguments.of("IllegalStateException(종료 중)", new IllegalStateException(SECRET_MESSAGE)),
				Arguments.of("RuntimeException", new RuntimeException(SECRET_MESSAGE)));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("submissionFailures")
	@DisplayName("AC-JR-A17 runner.run 이 거절·예외면 예외를 던지지 않고 failReasons(journeyId,userId,sessionId,EXECUTOR_REJECTED) 를 정확히 1회 호출한다")
	void recordsExecutorRejected(String label, RuntimeException failure) {
		doThrow(failure).when(runner).run(event);

		assertThatCode(() -> listener.onJourneyCreated(event)).doesNotThrowAnyException();

		verify(runner, times(1)).run(event);
		verify(journeyService, times(1)).failReasons(JOURNEY_ID, USER_ID, SESSION_ID,
				ReasonFailureCause.EXECUTOR_REJECTED);
	}

	@Test
	@DisplayName("AC-JR-A16·A17 failReasons 도 예외여도 리스너는 예외를 던지지 않는다(JRN-01 은 201 유지)")
	void doesNotPropagateDoubleFailure() {
		doThrow(new TaskRejectedException(SECRET_MESSAGE)).when(runner).run(event);
		doThrow(new IllegalStateException("기록 실패-비밀")).when(journeyService)
				.failReasons(JOURNEY_ID, USER_ID, SESSION_ID, ReasonFailureCause.EXECUTOR_REJECTED);

		assertThatCode(() -> listener.onJourneyCreated(event)).doesNotThrowAnyException();

		verify(journeyService, times(1)).failReasons(JOURNEY_ID, USER_ID, SESSION_ID,
				ReasonFailureCause.EXECUTOR_REJECTED);
	}

	@Test
	@DisplayName("AC-JR-A17 거절 시 WARN journey.reason.rejected journeyId·cause=EXECUTOR_REJECTED 1줄, 예외 메시지·userId·sessionId 는 없다")
	void warnsOnceWithoutSensitiveValues() {
		doThrow(new TaskRejectedException(SECRET_MESSAGE)).when(runner).run(event);
		try (LogCapture capture = LogCapture.of(JourneyCreatedEventListener.class)) {
			listener.onJourneyCreated(event);

			List<ILoggingEvent> rejected = capture.events().stream()
					.filter(e -> e.getFormattedMessage().contains("journey.reason.rejected")).toList();
			assertThat(rejected).hasSize(1);
			assertThat(rejected.get(0).getLevel()).isEqualTo(Level.WARN);
			assertThat(rejected.get(0).getFormattedMessage()).contains("journeyId=" + JOURNEY_ID,
					"cause=EXECUTOR_REJECTED");
			for (ILoggingEvent logged : capture.events()) {
				if (logged.getLevel().isGreaterOrEqual(Level.INFO)) {
					assertThat(logged.getFormattedMessage()).doesNotContain(SECRET_MESSAGE).doesNotContain(USER_ID)
							.doesNotContain(SESSION_ID);
				}
			}
		}
	}

	@Test
	@DisplayName("AC-JR-A16 이중 실패에서도 ERROR 로그는 남기지 않는다(WARN 만)")
	void doubleFailureLogsNoError() {
		doThrow(new TaskRejectedException(SECRET_MESSAGE)).when(runner).run(event);
		doThrow(new IllegalStateException("기록 실패")).when(journeyService)
				.failReasons(JOURNEY_ID, USER_ID, SESSION_ID, ReasonFailureCause.EXECUTOR_REJECTED);
		try (LogCapture capture = LogCapture.of(JourneyCreatedEventListener.class)) {
			assertThatCode(() -> listener.onJourneyCreated(event)).doesNotThrowAnyException();

			assertThat(capture.events()).isNotEmpty();
			assertThat(capture.events()).noneMatch(e -> e.getLevel() == Level.ERROR);
		}
	}
}
