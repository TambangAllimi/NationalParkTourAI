package com.npjourney.journey.event;

import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.JOURNEY_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.SESSION_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.USER_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyMap;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.service.JourneyEditedEvent;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.journey.service.ReasonFailureCause;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.ReasonResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.orchestration.LogCapture;
import com.npjourney.pipeline.orchestration.OrchestrationFixtures;
import com.npjourney.pipeline.port.ReasonGeneration;
import java.lang.reflect.Method;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * 편집 후 Step E 러너(AC-ED-S6 단위, S9 일부, S12·S13). 포트는 스텁, JourneyService 는 Mockito mock 이다.
 * 시간(sleep)에 의존하지 않고 CountDownLatch 로 결정적으로 만든다. runEdited 는 직접 호출하므로 @Async 가 개입하지 않는다.
 * 스냅샷은 항목 id 101~103(seqNo 1~3)이다.
 */
@DisplayName("ReasonGenerationRunner.runEdited·noteEditRevision (Spring 없음: 포트 스텁 + JourneyService mock)")
class EditedRunnerTest {

	private static final Duration LONG_TIMEOUT = Duration.ofSeconds(5);
	private static final Duration SHORT_TIMEOUT = Duration.ofMillis(100);
	private static final long LATCH_WAIT_SECONDS = 10;
	private static final String SECRET_MESSAGE = "비밀-예외-7a41";
	private static final JourneyResponseDto SNAPSHOT = OrchestrationFixtures.contractLikeResponse();

	private JourneyService journeyService;

	@BeforeEach
	void setUp() {
		journeyService = mock(JourneyService.class);
	}

	// ---- 도우미 ----

	private static JourneyEditedEvent eventOf(long revision, Long... targetItemIds) {
		return new JourneyEditedEvent(JOURNEY_ID, USER_ID, SESSION_ID, revision, SNAPSHOT, Set.of(targetItemIds));
	}

	private ReasonGenerationRunner runnerWith(ReasonGeneration port) {
		return new ReasonGenerationRunner(port, journeyService, LONG_TIMEOUT);
	}

	private static int trackedRevisions(ReasonGenerationRunner runner) throws Exception {
		Method hook = ReasonGenerationRunner.class.getDeclaredMethod("trackedEditRevisionCount");
		hook.setAccessible(true);
		return (int) hook.invoke(runner);
	}

	private static List<ReasonResultDto> allSlotReasons() {
		return List.of(new ReasonResultDto(1, "이유-1"), new ReasonResultDto(2, "이유-2"),
				new ReasonResultDto(3, "이유-3"));
	}

	/** 호출 기록 + 지정한 동작을 하는 포트 스텁. */
	private static final class ScriptedPort implements ReasonGeneration {

		private final AtomicInteger calls = new AtomicInteger();
		private final AtomicReference<TimelineDto> lastTimeline = new AtomicReference<>();
		private final AtomicReference<List<PlaceCandidateDto>> lastCandidates = new AtomicReference<>();
		private final Supplier<List<ReasonResultDto>> script;

		private ScriptedPort(Supplier<List<ReasonResultDto>> script) {
			this.script = script;
		}

		static ScriptedPort returning(List<ReasonResultDto> results) {
			return new ScriptedPort(() -> results);
		}

		static ScriptedPort throwing(RuntimeException failure) {
			return new ScriptedPort(() -> {
				throw failure;
			});
		}

		@Override
		public List<ReasonResultDto> generate(TimelineDto timeline, List<PlaceCandidateDto> candidates) {
			calls.incrementAndGet();
			lastTimeline.set(timeline);
			lastCandidates.set(candidates);
			return script.get();
		}

		int calls() {
			return calls.get();
		}

		TimelineDto lastTimeline() {
			return lastTimeline.get();
		}

		List<PlaceCandidateDto> lastCandidates() {
			return lastCandidates.get();
		}
	}

	/** 진입을 알리고 release 까지 기다린 뒤 결과를 돌려주는 포트. */
	private static final class BlockingPort implements ReasonGeneration {

		private final CountDownLatch entered = new CountDownLatch(1);
		private final CountDownLatch release = new CountDownLatch(1);
		private final List<ReasonResultDto> results;

		private BlockingPort(List<ReasonResultDto> results) {
			this.results = results;
		}

		@Override
		public List<ReasonResultDto> generate(TimelineDto timeline, List<PlaceCandidateDto> candidates) {
			entered.countDown();
			try {
				if (!release.await(LATCH_WAIT_SECONDS, TimeUnit.SECONDS)) {
					throw new IllegalStateException("테스트 래치가 풀리지 않았다.");
				}
			}
			catch (InterruptedException interrupted) {
				Thread.currentThread().interrupt();
				throw new IllegalStateException("취소되었다.", interrupted);
			}
			return results;
		}

		boolean awaitEntered() throws InterruptedException {
			return entered.await(LATCH_WAIT_SECONDS, TimeUnit.SECONDS);
		}

		void release() {
			release.countDown();
		}
	}

	@SuppressWarnings("unchecked")
	private Map<Long, String> appliedReasons() {
		ArgumentCaptor<Map<Long, String>> captor = ArgumentCaptor.forClass(Map.class);
		verify(journeyService, times(1)).applyEditedReasons(eq(JOURNEY_ID), captor.capture());
		return captor.getValue();
	}

	// ---- S1·S9: 호출·저장 ----

	@Test
	@DisplayName("AC-ED-S1·S9 포트를 전체 슬롯 타임라인·빈 후보로 1회 호출하고 대상 itemId 의 이유만 itemId 키로 저장한다(DONE 은 서비스가 정한다)")
	void callsPortOnceWithFullTimelineAndSavesTargetsByItemId() throws Exception {
		ScriptedPort port = ScriptedPort.returning(allSlotReasons());
		ReasonGenerationRunner runner = runnerWith(port);
		JourneyEditedEvent event = eventOf(10, 102L, 103L);
		runner.noteEditRevision(JOURNEY_ID, 10);

		runner.runEdited(event);

		assertThat(port.calls()).isEqualTo(1);
		assertThat(port.lastTimeline()).isEqualTo(ReasonGenerationRunner.toTimeline(SNAPSHOT));
		assertThat(port.lastTimeline().slots()).hasSize(3);
		assertThat(port.lastCandidates()).isEmpty();
		assertThat(appliedReasons()).isEqualTo(Map.of(102L, "이유-2", 103L, "이유-3"));
		verify(journeyService, never()).failEditedReasons(any(), any(), any(), any());
		assertThat(trackedRevisions(runner)).isZero();
	}

	@Test
	@DisplayName("AC-ED-S9 사용자 컨텍스트 없이 호출한다: 포트 입력에 userId·sessionId·출발지가 없다(TimelineDto 필드는 장소·시각뿐)")
	void portInputHasNoUserContext() {
		ScriptedPort port = ScriptedPort.returning(allSlotReasons());
		ReasonGenerationRunner runner = runnerWith(port);
		runner.noteEditRevision(JOURNEY_ID, 10);

		runner.runEdited(eventOf(10, 101L));

		String text = port.lastTimeline().toString();
		assertThat(text).doesNotContain(USER_ID).doesNotContain(SESSION_ID).doesNotContain(OrchestrationFixtures.ORIGIN_NAME);
		assertThat(port.lastCandidates()).isEmpty();
	}

	// ---- S13: 정규화 ----

	@Test
	@DisplayName("AC-ED-S13 공백·빈 문자열은 제외하고 대상이 아닌 seqNo·모르는 seqNo 도 제외한다")
	void normalizationDropsBlankNonTargetAndUnknown() {
		ScriptedPort port = ScriptedPort.returning(List.of(
				new ReasonResultDto(1, "대상 아님"),
				new ReasonResultDto(2, "   "),
				new ReasonResultDto(3, "  앞뒤 공백 제거  "),
				new ReasonResultDto(99, "모르는 seqNo")));
		ReasonGenerationRunner runner = runnerWith(port);
		runner.noteEditRevision(JOURNEY_ID, 10);

		runner.runEdited(eventOf(10, 102L, 103L));

		assertThat(appliedReasons()).isEqualTo(Map.of(103L, "앞뒤 공백 제거"));
	}

	@Test
	@DisplayName("AC-ED-S13 500자는 그대로, 501자는 500자로 자르고, 같은 seqNo 는 첫 값만 쓴다")
	void normalizationTruncatesAndKeepsFirstDuplicate() {
		String exactly500 = "가".repeat(500);
		String over500 = "나".repeat(501);
		ScriptedPort port = ScriptedPort.returning(List.of(
				new ReasonResultDto(2, exactly500),
				new ReasonResultDto(3, over500),
				new ReasonResultDto(3, "두 번째 값")));
		ReasonGenerationRunner runner = runnerWith(port);
		runner.noteEditRevision(JOURNEY_ID, 10);

		runner.runEdited(eventOf(10, 102L, 103L));

		Map<Long, String> applied = appliedReasons();
		assertThat(applied.get(102L)).isEqualTo(exactly500).hasSize(500);
		assertThat(applied.get(103L)).isEqualTo("나".repeat(500)).hasSize(500);
	}

	@Test
	@DisplayName("AC-ED-S13 남는 결과가 없으면 EMPTY_RESULT 로 failEditedReasons 를 1회 호출하고 저장하지 않는다")
	void emptyAfterNormalizationIsEmptyResult() {
		ScriptedPort port = ScriptedPort.returning(List.of(new ReasonResultDto(1, "대상 아님"),
				new ReasonResultDto(2, " ")));
		ReasonGenerationRunner runner = runnerWith(port);
		runner.noteEditRevision(JOURNEY_ID, 10);

		runner.runEdited(eventOf(10, 102L, 103L));

		verify(journeyService, times(1)).failEditedReasons(JOURNEY_ID, USER_ID, SESSION_ID,
				ReasonFailureCause.EMPTY_RESULT);
		verify(journeyService, never()).applyEditedReasons(any(), anyMap());
	}

	// ---- S7·S12: 실패 기록 ----

	@Test
	@DisplayName("AC-ED-S7 포트 예외: LLM_CALL_FAILED → cause=LLM_CALL_FAILED, 그 밖의 RuntimeException → PORT_ERROR(failEditedReasons 1회)")
	void portFailuresAreRecordedWithCause() {
		ReasonGenerationRunner llm = runnerWith(
				ScriptedPort.throwing(new BusinessException(ErrorCode.LLM_CALL_FAILED)));
		llm.noteEditRevision(JOURNEY_ID, 10);
		llm.runEdited(eventOf(10, 102L));
		verify(journeyService, times(1)).failEditedReasons(JOURNEY_ID, USER_ID, SESSION_ID,
				ReasonFailureCause.LLM_CALL_FAILED);

		ReasonGenerationRunner generic = runnerWith(ScriptedPort.throwing(new IllegalStateException(SECRET_MESSAGE)));
		generic.noteEditRevision(JOURNEY_ID, 11);
		generic.runEdited(eventOf(11, 102L));
		verify(journeyService, times(1)).failEditedReasons(JOURNEY_ID, USER_ID, SESSION_ID,
				ReasonFailureCause.PORT_ERROR);
		verify(journeyService, never()).applyEditedReasons(any(), anyMap());
	}

	@Test
	@DisplayName("AC-ED-S7 호출자 타임아웃이면 cause=TIMEOUT 으로 기록한다")
	void timeoutIsRecorded() {
		BlockingPort hanging = new BlockingPort(allSlotReasons());
		ReasonGenerationRunner runner = new ReasonGenerationRunner(hanging, journeyService, SHORT_TIMEOUT);
		runner.noteEditRevision(JOURNEY_ID, 10);

		runner.runEdited(eventOf(10, 102L));

		verify(journeyService, times(1)).failEditedReasons(JOURNEY_ID, USER_ID, SESSION_ID,
				ReasonFailureCause.TIMEOUT);
		hanging.release();
	}

	@Test
	@DisplayName("AC-ED-S12 결과 저장(applyEditedReasons)이 예외면 failEditedReasons(SAVE_FAILED) 를 1회 호출하고 예외를 던지지 않는다")
	void saveFailureIsRecorded() {
		doThrow(new IllegalStateException(SECRET_MESSAGE)).when(journeyService).applyEditedReasons(any(), anyMap());
		ReasonGenerationRunner runner = runnerWith(ScriptedPort.returning(allSlotReasons()));
		runner.noteEditRevision(JOURNEY_ID, 10);

		assertThatCode(() -> runner.runEdited(eventOf(10, 102L))).doesNotThrowAnyException();

		verify(journeyService, times(1)).failEditedReasons(JOURNEY_ID, USER_ID, SESSION_ID,
				ReasonFailureCause.SAVE_FAILED);
	}

	@Test
	@DisplayName("AC-ED-S12 failEditedReasons 도 예외여도 러너는 예외를 던지지 않고 WARN 만 남기며 메시지·userId·sessionId 는 로그에 없다")
	void doubleFailureDoesNotPropagate() {
		doThrow(new IllegalStateException("기록 실패-비밀")).when(journeyService)
				.failEditedReasons(any(), any(), any(), any());
		ReasonGenerationRunner runner = runnerWith(ScriptedPort.throwing(new IllegalStateException(SECRET_MESSAGE)));
		runner.noteEditRevision(JOURNEY_ID, 10);
		try (LogCapture capture = LogCapture.of(ReasonGenerationRunner.class)) {
			assertThatCode(() -> runner.runEdited(eventOf(10, 102L))).doesNotThrowAnyException();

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
	@DisplayName("AC-ED-S12 스냅샷에 timing 이 없어 타임라인을 만들 수 없으면 INVALID_TIMELINE 으로 기록하고 포트를 부르지 않는다")
	void invalidSnapshotIsRecorded() {
		JourneyResponseDto base = SNAPSHOT;
		JourneyResponseDto withoutTiming = new JourneyResponseDto(base.journeyId(), base.title(), base.region(),
				base.status(), base.durationType(), base.transport(), base.startDate(), base.items(), base.origin(),
				null, base.segments(), base.routeEstimated(), base.reasonStatus(), base.memo(), base.mapRoute(),
				base.createdAt(), base.updatedAt());
		JourneyEditedEvent event = new JourneyEditedEvent(JOURNEY_ID, USER_ID, SESSION_ID, 10, withoutTiming,
				Set.of(102L));
		ScriptedPort port = ScriptedPort.returning(allSlotReasons());
		ReasonGenerationRunner runner = runnerWith(port);
		runner.noteEditRevision(JOURNEY_ID, 10);

		assertThatCode(() -> runner.runEdited(event)).doesNotThrowAnyException();

		assertThat(port.calls()).isZero();
		verify(journeyService, times(1)).failEditedReasons(JOURNEY_ID, USER_ID, SESSION_ID,
				ReasonFailureCause.INVALID_TIMELINE);
	}

	// ---- S6: 최신 편집 우선 ----

	@Test
	@DisplayName("AC-ED-S6 더 최신 리비전이 기록되면 이전 편집의 실행은 폐기된다(저장·FAILED 기록 모두 없음), 최신 편집은 저장한다")
	void supersededRunIsDiscarded() throws Exception {
		ScriptedPort port = ScriptedPort.returning(allSlotReasons());
		ReasonGenerationRunner runner = runnerWith(port);
		runner.noteEditRevision(JOURNEY_ID, 10);
		runner.noteEditRevision(JOURNEY_ID, 11);

		runner.runEdited(eventOf(10, 102L));

		verify(journeyService, never()).applyEditedReasons(any(), anyMap());
		verify(journeyService, never()).failEditedReasons(any(), any(), any(), any());

		runner.runEdited(eventOf(11, 102L, 103L));

		assertThat(appliedReasons()).isEqualTo(Map.of(102L, "이유-2", 103L, "이유-3"));
		assertThat(trackedRevisions(runner)).as("완료 후 레지스트리는 비어 있다").isZero();
	}

	@Test
	@DisplayName("AC-ED-S6 실행 중에 더 최신 편집이 들어오면 먼저 시작한 실행의 결과는 저장되지 않고 최신 편집의 결과만 저장된다")
	void runSupersededWhileInFlightIsDiscarded() throws Exception {
		BlockingPort blocking = new BlockingPort(allSlotReasons());
		ReasonGenerationRunner runner = runnerWith(blocking);
		runner.noteEditRevision(JOURNEY_ID, 10);
		Thread first = new Thread(() -> runner.runEdited(eventOf(10, 102L)));
		first.start();
		assertThat(blocking.awaitEntered()).isTrue();

		runner.noteEditRevision(JOURNEY_ID, 11);
		blocking.release();
		first.join(TimeUnit.SECONDS.toMillis(LATCH_WAIT_SECONDS));

		assertThat(first.isAlive()).isFalse();
		verify(journeyService, never()).applyEditedReasons(any(), anyMap());
		verify(journeyService, never()).failEditedReasons(any(), any(), any(), any());

		runner.runEdited(eventOf(11, 103L));

		assertThat(appliedReasons()).isEqualTo(Map.of(103L, "이유-3"));
		assertThat(trackedRevisions(runner)).isZero();
	}

	@Test
	@DisplayName("AC-ED-S6 리비전은 최댓값만 반영한다(10 뒤에 9 를 기록해도 최신은 10)")
	void lowerRevisionDoesNotReplaceLatest() throws Exception {
		ScriptedPort port = ScriptedPort.returning(allSlotReasons());
		ReasonGenerationRunner runner = runnerWith(port);
		runner.noteEditRevision(JOURNEY_ID, 10);
		runner.noteEditRevision(JOURNEY_ID, 9);

		runner.runEdited(eventOf(9, 102L));
		verify(journeyService, never()).applyEditedReasons(any(), anyMap());

		runner.runEdited(eventOf(10, 102L));
		assertThat(appliedReasons()).isEqualTo(Map.of(102L, "이유-2"));
		assertThat(trackedRevisions(runner)).isZero();
	}

	@Test
	@DisplayName("AC-ED-S6 Journey 별로 독립이다(다른 Journey 의 최신 리비전이 영향을 주지 않는다)")
	void revisionsAreTrackedPerJourney() throws Exception {
		UUID otherJourney = UUID.fromString("11111111-2222-4333-8444-555555555555");
		ScriptedPort port = ScriptedPort.returning(allSlotReasons());
		ReasonGenerationRunner runner = runnerWith(port);
		runner.noteEditRevision(otherJourney, 50);
		runner.noteEditRevision(JOURNEY_ID, 10);

		runner.runEdited(eventOf(10, 102L));

		verify(journeyService, times(1)).applyEditedReasons(eq(JOURNEY_ID), anyMap());
		assertThat(trackedRevisions(runner)).as("다른 Journey 의 항목은 남는다").isEqualTo(1);
	}

	@Test
	@DisplayName("AC-ED-S6 noteEditRevision 직후 레지스트리는 1건이고, 실패로 끝난 실행도 항목을 정리한다")
	void registryIsCleanedAfterFailure() throws Exception {
		ReasonGenerationRunner runner = runnerWith(ScriptedPort.throwing(new IllegalStateException(SECRET_MESSAGE)));
		runner.noteEditRevision(JOURNEY_ID, 10);
		assertThat(trackedRevisions(runner)).isEqualTo(1);

		runner.runEdited(eventOf(10, 102L));

		assertThat(trackedRevisions(runner)).isZero();
	}

	@Test
	@DisplayName("AC-ED-S6 폐기는 INFO journey.reason.superseded journeyId·revision·latest 한 줄이고 민감 값을 남기지 않는다")
	void discardLogsSupersededLine() {
		ReasonGenerationRunner runner = runnerWith(ScriptedPort.returning(allSlotReasons()));
		runner.noteEditRevision(JOURNEY_ID, 10);
		runner.noteEditRevision(JOURNEY_ID, 11);
		try (LogCapture capture = LogCapture.of(ReasonGenerationRunner.class)) {
			runner.runEdited(eventOf(10, 102L));

			List<ILoggingEvent> superseded = capture.events().stream()
					.filter(logged -> logged.getFormattedMessage().contains("journey.reason.superseded")).toList();
			assertThat(superseded).hasSize(1);
			assertThat(superseded.get(0).getLevel()).isEqualTo(Level.INFO);
			assertThat(superseded.get(0).getFormattedMessage()).contains("journeyId=" + JOURNEY_ID, "revision=10",
					"latest=11");
			List<String> texts = new ArrayList<>(capture.fullTexts());
			for (String text : texts) {
				assertThat(text).doesNotContain(USER_ID).doesNotContain(SESSION_ID).doesNotContain("이유-");
			}
		}
	}

	@Test
	@DisplayName("노트 없이 실행해도 포트 예외를 던지지 않는다(방어: 어떤 경우에도 러너는 예외를 밖으로 던지지 않는다)")
	void neverThrowsEvenWithoutNote() {
		ReasonGenerationRunner runner = runnerWith(ScriptedPort.throwing(new IllegalStateException(SECRET_MESSAGE)));

		assertThatCode(() -> runner.runEdited(eventOf(10, 102L))).doesNotThrowAnyException();
		verifyNoInteractionsApply();
	}

	private void verifyNoInteractionsApply() {
		verify(journeyService, never()).applyEditedReasons(any(), anyMap());
	}

	@Test
	@DisplayName("JourneyService 를 쓰지 않는 단계에서는 호출이 없다(noteEditRevision 은 서비스에 접근하지 않는다)")
	void noteEditRevisionDoesNotTouchService() {
		ReasonGenerationRunner runner = runnerWith(ScriptedPort.returning(allSlotReasons()));

		runner.noteEditRevision(JOURNEY_ID, 10);

		verifyNoInteractions(journeyService);
	}
}
