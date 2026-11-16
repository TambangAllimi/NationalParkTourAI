package com.npjourney.journey.event;

import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.JOURNEY_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.SESSION_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.USER_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.npjourney.journey.service.JourneyEditedEvent;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.journey.service.ReasonFailureCause;
import com.npjourney.pipeline.orchestration.LogCapture;
import com.npjourney.pipeline.orchestration.OrchestrationFixtures;
import java.lang.reflect.Method;
import java.util.Set;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.InOrder;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 편집 이벤트 리스너(AC-ED-S12, D6 의 onJourneyEdited 부분): 리비전을 기록하고 제출만 하며 어떤 예외도 밖으로 던지지 않는다.
 * 러너·서비스는 Mockito mock 이다.
 */
@DisplayName("JourneyCreatedEventListener.onJourneyEdited (Spring 없음: ReasonGenerationRunner·JourneyService mock)")
class EditedListenerTest {

	private static final String SECRET_MESSAGE = "큐-가득-비밀-3c9e";
	private static final long REVISION = 77L;

	private ReasonGenerationRunner runner;
	private JourneyService journeyService;
	private JourneyCreatedEventListener listener;
	private JourneyEditedEvent event;

	@BeforeEach
	void setUp() {
		runner = mock(ReasonGenerationRunner.class);
		journeyService = mock(JourneyService.class);
		listener = new JourneyCreatedEventListener(runner, journeyService);
		event = new JourneyEditedEvent(JOURNEY_ID, USER_ID, SESSION_ID, REVISION,
				OrchestrationFixtures.contractLikeResponse(), Set.of(102L, 103L));
	}

	@Test
	@DisplayName("AC-ED-S12 정상: runner.noteEditRevision(journeyId, revision) 다음 runner.runEdited(event) 를 1회 호출하고 서비스에는 접근하지 않는다")
	void notesRevisionThenSubmits() {
		listener.onJourneyEdited(event);

		InOrder order = inOrder(runner);
		order.verify(runner).noteEditRevision(JOURNEY_ID, REVISION);
		order.verify(runner).runEdited(event);
		verifyNoMoreInteractions(runner);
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
	@DisplayName("AC-ED-S12 runEdited 가 거절·예외면 예외를 던지지 않고 failEditedReasons(journeyId,userId,sessionId,EXECUTOR_REJECTED) 를 정확히 1회 호출한다")
	void recordsExecutorRejected(String label, RuntimeException failure) {
		doThrow(failure).when(runner).runEdited(event);

		assertThatCode(() -> listener.onJourneyEdited(event)).doesNotThrowAnyException();

		verify(runner, times(1)).runEdited(event);
		verify(journeyService, times(1)).failEditedReasons(JOURNEY_ID, USER_ID, SESSION_ID,
				ReasonFailureCause.EXECUTOR_REJECTED);
	}

	@Test
	@DisplayName("AC-ED-S12 failEditedReasons 도 예외여도 리스너는 예외를 던지지 않는다(이중 실패 비전파, EDT-02 는 200 유지)")
	void doesNotPropagateDoubleFailure() {
		doThrow(new TaskRejectedException(SECRET_MESSAGE)).when(runner).runEdited(event);
		doThrow(new IllegalStateException("기록 실패-비밀")).when(journeyService)
				.failEditedReasons(JOURNEY_ID, USER_ID, SESSION_ID, ReasonFailureCause.EXECUTOR_REJECTED);

		assertThatCode(() -> listener.onJourneyEdited(event)).doesNotThrowAnyException();

		verify(journeyService, times(1)).failEditedReasons(JOURNEY_ID, USER_ID, SESSION_ID,
				ReasonFailureCause.EXECUTOR_REJECTED);
	}

	@Test
	@DisplayName("AC-ED-S12 noteEditRevision 이 예외여도 리스너는 예외를 던지지 않는다")
	void noteRevisionFailureDoesNotPropagate() {
		doThrow(new IllegalStateException(SECRET_MESSAGE)).when(runner).noteEditRevision(JOURNEY_ID, REVISION);

		assertThatCode(() -> listener.onJourneyEdited(event)).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("AC-ED-S12 이중 실패에서도 ERROR 로그는 남기지 않고(WARN 만) 예외 메시지·userId·sessionId 는 INFO 이상 로그에 없다")
	void doubleFailureLogsNoErrorAndNoSecrets() {
		doThrow(new TaskRejectedException(SECRET_MESSAGE)).when(runner).runEdited(event);
		doThrow(new IllegalStateException("기록 실패-비밀")).when(journeyService)
				.failEditedReasons(JOURNEY_ID, USER_ID, SESSION_ID, ReasonFailureCause.EXECUTOR_REJECTED);
		try (LogCapture capture = LogCapture.of(JourneyCreatedEventListener.class)) {
			assertThatCode(() -> listener.onJourneyEdited(event)).doesNotThrowAnyException();

			assertThat(capture.events()).isNotEmpty();
			assertThat(capture.events()).noneMatch(logged -> logged.getLevel() == Level.ERROR);
			for (ILoggingEvent logged : capture.events()) {
				if (logged.getLevel().isGreaterOrEqual(Level.INFO)) {
					assertThat(logged.getFormattedMessage()).doesNotContain(SECRET_MESSAGE).doesNotContain("기록 실패-비밀")
							.doesNotContain(USER_ID).doesNotContain(SESSION_ID);
				}
			}
		}
	}

	@Test
	@DisplayName("AC-ED-D6 onJourneyEdited 는 @TransactionalEventListener(phase=AFTER_COMMIT, fallbackExecution=false) 다")
	void listensAfterCommitOnly() throws NoSuchMethodException {
		Method method = JourneyCreatedEventListener.class.getMethod("onJourneyEdited", JourneyEditedEvent.class);

		TransactionalEventListener annotation = method.getAnnotation(TransactionalEventListener.class);

		assertThat(annotation).isNotNull();
		assertThat(annotation.phase()).isEqualTo(TransactionPhase.AFTER_COMMIT);
		assertThat(annotation.fallbackExecution()).isFalse();
	}
}
