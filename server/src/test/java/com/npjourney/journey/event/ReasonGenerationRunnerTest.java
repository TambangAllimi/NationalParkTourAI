package com.npjourney.journey.event;

import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.JOURNEY_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.SESSION_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.USER_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.kst;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.junit.jupiter.api.Assertions.assertTimeoutPreemptively;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import ch.qos.logback.classic.spi.IThrowableProxy;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneyTimingDto;
import com.npjourney.journey.service.JourneyCreatedEvent;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.journey.service.ReasonFailureCause;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.ReasonResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.orchestration.LogCapture;
import com.npjourney.pipeline.orchestration.OrchestrationFixtures;
import com.npjourney.pipeline.port.ReasonGeneration;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Supplier;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.security.core.context.SecurityContextHolder;

/**
 * Step E 러너(AC-JR-A3~A6, A10 일부, A11, A12, A14~A16). JourneyService 는 Mockito mock, 포트는 스텁이다.
 * 시간(sleep)에 의존하지 않고 CountDownLatch 로 결정적으로 만든다. toTimeline·toReasonMap 이 package-private 이라
 * 같은 패키지에 둔다.
 */
@DisplayName("ReasonGenerationRunner (Spring 없음: 포트 스텁 + JourneyService mock)")
class ReasonGenerationRunnerTest {

	private static final Duration LONG_TIMEOUT = Duration.ofSeconds(5);
	private static final Duration SHORT_TIMEOUT = Duration.ofMillis(100);
	private static final Duration TEST_GUARD = Duration.ofSeconds(30);
	private static final long LATCH_WAIT_SECONDS = 10;
	private static final JourneyResponseDto SNAPSHOT = OrchestrationFixtures.contractLikeResponse();
	private static final String SECRET_MESSAGE = "비밀-예외-9f2a";

	private JourneyService journeyService;
	private JourneyCreatedEvent event;

	@BeforeEach
	void setUp() {
		SecurityContextHolder.clearContext();
		journeyService = mock(JourneyService.class);
		event = eventOf(SNAPSHOT);
	}

	// ---- 도우미 ----

	private static JourneyCreatedEvent eventOf(JourneyResponseDto snapshot) {
		return new JourneyCreatedEvent(JOURNEY_ID, USER_ID, SESSION_ID, snapshot);
	}

	private ReasonGenerationRunner runnerWith(ReasonGeneration port) {
		return new ReasonGenerationRunner(port, journeyService, LONG_TIMEOUT);
	}

	private static List<ReasonResultDto> allSlotReasons() {
		return List.of(new ReasonResultDto(1, "이유-1"), new ReasonResultDto(2, "이유-2"),
				new ReasonResultDto(3, "이유-3"));
	}

	private static List<ReasonResultDto> raise(Throwable failure) {
		if (failure instanceof RuntimeException runtime) {
			throw runtime;
		}
		if (failure instanceof Error error) {
			throw error;
		}
		throw new IllegalArgumentException("unchecked 예외만 지원한다");
	}

	private static JourneyResponseDto snapshotWith(JourneyTimingDto timing, List<JourneyItemResponseDto> items) {
		JourneyResponseDto base = SNAPSHOT;
		return new JourneyResponseDto(base.journeyId(), base.title(), base.region(), base.status(),
				base.durationType(), base.transport(), base.startDate(), items, base.origin(), timing, base.segments(),
				base.routeEstimated(), base.reasonStatus(), base.memo(), base.mapRoute(), base.createdAt(),
				base.updatedAt());
	}

	private static JourneyItemResponseDto itemWith(JourneyItemResponseDto base, java.time.OffsetDateTime arrival,
			Integer durationMin) {
		return new JourneyItemResponseDto(base.itemId(), base.seqNo(), base.placeType(), base.placeRefId(),
				base.placeName(), base.category(), base.lat(), base.lng(), arrival, base.departureTime(), durationMin,
				base.travelTimeToNextMin(), base.travelEstimated(), base.completed(), base.recommendReason(),
				base.source(), base.sourceUrl(), base.addedVia());
	}

	private static List<JourneyItemResponseDto> itemsWithSecond(JourneyItemResponseDto replaced) {
		List<JourneyItemResponseDto> items = new ArrayList<>(SNAPSHOT.items());
		items.set(1, replaced);
		return items;
	}

	private static String textOf(ILoggingEvent loggingEvent) {
		StringBuilder text = new StringBuilder(loggingEvent.getFormattedMessage());
		for (IThrowableProxy throwable = loggingEvent.getThrowableProxy(); throwable != null;
				throwable = throwable.getCause()) {
			text.append(' ').append(throwable.getMessage());
		}
		return text.toString();
	}

	/** INFO 이상 이벤트만(DEBUG 의 스택트레이스는 이 단언 대상이 아니다 — Handoff 2.11). */
	private static List<ILoggingEvent> infoOrAbove(LogCapture capture) {
		return capture.events().stream().filter(e -> e.getLevel().isGreaterOrEqual(Level.INFO)).toList();
	}

	private static List<ILoggingEvent> warnings(LogCapture capture) {
		return capture.events().stream().filter(e -> e.getLevel() == Level.WARN).toList();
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

		static ScriptedPort throwing(Throwable failure) {
			return new ScriptedPort(() -> raise(failure));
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

	/** 인터럽트가 올 때까지 대기하는 포트. 진입·인터럽트 수신을 래치로 알린다. */
	private static final class HangingPort implements ReasonGeneration {

		private final CountDownLatch entered = new CountDownLatch(1);
		private final CountDownLatch interrupted = new CountDownLatch(1);
		private final CountDownLatch release = new CountDownLatch(1);

		@Override
		public List<ReasonResultDto> generate(TimelineDto timeline, List<PlaceCandidateDto> candidates) {
			entered.countDown();
			try {
				release.await();
			}
			catch (InterruptedException e) {
				interrupted.countDown();
				Thread.currentThread().interrupt();
				throw new IllegalStateException("취소됨");
			}
			return List.of();
		}
	}

	// ---- 성공 경로 ----

	@Test
	@DisplayName("AC-JR-A1·A10 단위: 포트가 슬롯별 이유를 돌려주면 updateReasons(journeyId, seqNo→이유) 1회, failReasons 0회")
	void savesReasonsBySeqNo() {
		ScriptedPort port = ScriptedPort.returning(allSlotReasons());

		runnerWith(port).run(event);

		verify(journeyService).updateReasons(JOURNEY_ID, Map.of(1, "이유-1", 2, "이유-2", 3, "이유-3"));
		verify(journeyService, never()).failReasons(any(), any(), any(), any());
		assertThat(port.calls()).isEqualTo(1);
	}

	@Test
	@DisplayName("AC-JR-A2 단위: 일부 슬롯(1·3)만 돌려주면 그 슬롯만 updateReasons 맵에 담긴다")
	void savesOnlyReturnedSlots() {
		ScriptedPort port = ScriptedPort.returning(
				List.of(new ReasonResultDto(1, "이유-1"), new ReasonResultDto(3, "이유-3")));

		runnerWith(port).run(event);

		verify(journeyService).updateReasons(JOURNEY_ID, Map.of(1, "이유-1", 3, "이유-3"));
		verify(journeyService, never()).failReasons(any(), any(), any(), any());
	}

	@Test
	@DisplayName("AC-JR-A14 연결: 포트 결과는 정규화(공백 제거·빈 문구·미지 seqNo 제외)한 뒤 저장한다")
	void normalizesPortResultBeforeSaving() {
		ScriptedPort port = ScriptedPort.returning(List.of(new ReasonResultDto(1, "  앞뒤 공백  "),
				new ReasonResultDto(2, "정상"), new ReasonResultDto(3, "   "), new ReasonResultDto(99, "미지")));

		runnerWith(port).run(event);

		verify(journeyService).updateReasons(JOURNEY_ID, Map.of(1, "앞뒤 공백", 2, "정상"));
	}

	@Test
	@DisplayName("AC-JR-A10 단위: 포트에는 스냅샷으로 만든 타임라인과 빈 후보 목록만 전달된다")
	void passesTimelineFromSnapshotAndEmptyCandidates() {
		ScriptedPort port = ScriptedPort.returning(allSlotReasons());

		runnerWith(port).run(event);

		assertThat(port.lastTimeline()).isEqualTo(ReasonGenerationRunner.toTimeline(SNAPSHOT));
		assertThat(port.lastTimeline().slots()).hasSize(3);
		assertThat(port.lastCandidates()).isEmpty();
	}

	@Test
	@DisplayName("AC-JR-A12 단위: SecurityContext 가 비어 있는 스레드에서도 예외 없이 DONE 저장까지 끝난다")
	void worksWithoutSecurityContext() {
		assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();

		assertThatCode(() -> runnerWith(ScriptedPort.returning(allSlotReasons())).run(event))
				.doesNotThrowAnyException();

		verify(journeyService).updateReasons(any(), any());
	}

	@Test
	@DisplayName("AC-JR-A1 성공 시 INFO journey.reason.done 1줄: journeyId·status=DONE·elapsedMs·applied=3·total=3, 이유 본문·식별 값 없음, WARN 없음")
	void logsOneInfoLineOnSuccess() {
		try (LogCapture capture = LogCapture.of(ReasonGenerationRunner.class)) {
			runnerWith(ScriptedPort.returning(allSlotReasons())).run(event);

			List<ILoggingEvent> infos = capture.events().stream().filter(e -> e.getLevel() == Level.INFO)
					.filter(e -> e.getFormattedMessage().contains("journey.reason.done")).toList();
			assertThat(infos).hasSize(1);
			String message = infos.get(0).getFormattedMessage();
			assertThat(message).contains("journey.reason.done", "journeyId=" + JOURNEY_ID, "status=DONE",
					"elapsedMs=", "applied=3", "total=3");
			assertThat(message).doesNotContain("이유-1").doesNotContain(USER_ID).doesNotContain(SESSION_ID);
			assertThat(warnings(capture)).isEmpty();
		}
	}

	// ---- 실패 원인 (A3~A5) ----

	static Stream<Arguments> portFailures() {
		return Stream.of(
				Arguments.of("BusinessException(LLM_CALL_FAILED)", new BusinessException(ErrorCode.LLM_CALL_FAILED),
						ReasonFailureCause.LLM_CALL_FAILED),
				Arguments.of("BusinessException(ROUTE_CALL_FAILED)", new BusinessException(ErrorCode.ROUTE_CALL_FAILED),
						ReasonFailureCause.PORT_ERROR),
				Arguments.of("BusinessException(INVALID_REQUEST)", new BusinessException(ErrorCode.INVALID_REQUEST),
						ReasonFailureCause.PORT_ERROR),
				Arguments.of("RuntimeException", new RuntimeException(SECRET_MESSAGE), ReasonFailureCause.PORT_ERROR),
				Arguments.of("IllegalStateException", new IllegalStateException("상태 이상"),
						ReasonFailureCause.PORT_ERROR),
				Arguments.of("Error(AssertionError)", new AssertionError("에러"), ReasonFailureCause.PORT_ERROR));
	}

	@ParameterizedTest(name = "[{index}] {0} → {2}")
	@MethodSource("portFailures")
	@DisplayName("AC-JR-A3·A4 포트 예외 종류별 원인으로 failReasons 를 1회 호출하고 updateReasons 는 호출하지 않으며 예외를 던지지 않는다")
	void recordsPortFailureCause(String label, Throwable failure, ReasonFailureCause cause) {
		ScriptedPort port = ScriptedPort.throwing(failure);

		assertThatCode(() -> runnerWith(port).run(event)).doesNotThrowAnyException();

		verify(journeyService).failReasons(JOURNEY_ID, USER_ID, SESSION_ID, cause);
		verify(journeyService, never()).updateReasons(any(), any());
		assertThat(port.calls()).isEqualTo(1);
	}

	static Stream<Arguments> emptyResults() {
		return Stream.of(
				Arguments.of("빈 목록", List.of()),
				Arguments.of("공백뿐인 이유", List.of(new ReasonResultDto(1, "   "), new ReasonResultDto(2, ""),
						new ReasonResultDto(3, "　　"))),
				Arguments.of("스냅샷에 없는 seqNo 만", List.of(new ReasonResultDto(99, "미지"),
						new ReasonResultDto(0, "영번"))));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("emptyResults")
	@DisplayName("AC-JR-A5 정규화 후 반영할 슬롯이 0개면 EMPTY_RESULT 로 failReasons, updateReasons 는 호출하지 않는다(포트는 1회 호출됨)")
	void recordsEmptyResult(String label, List<ReasonResultDto> results) {
		ScriptedPort port = ScriptedPort.returning(results);

		assertThatCode(() -> runnerWith(port).run(event)).doesNotThrowAnyException();

		verify(journeyService).failReasons(JOURNEY_ID, USER_ID, SESSION_ID, ReasonFailureCause.EMPTY_RESULT);
		verify(journeyService, never()).updateReasons(any(), any());
		assertThat(port.calls()).isEqualTo(1);
	}

	@Test
	@DisplayName("AC-JR-A3 포트가 null 을 돌려줘도(계약 위반) 예외 없이 FAILED 로 기록하고 updateReasons 는 호출하지 않는다")
	void recordsFailureWhenPortReturnsNull() {
		ScriptedPort port = new ScriptedPort(() -> null);

		assertThatCode(() -> runnerWith(port).run(event)).doesNotThrowAnyException();

		verify(journeyService).failReasons(any(), any(), any(), any());
		verify(journeyService, never()).updateReasons(any(), any());
	}

	@Test
	@DisplayName("AC-JR-A4 단위: 실패 시 WARN 1줄(cause=PORT_ERROR·errorType=RuntimeException)이고 예외 메시지·userId·sessionId 는 INFO 이상 로그에 없다")
	void warnsWithoutExceptionMessage() {
		try (LogCapture capture = LogCapture.of(ReasonGenerationRunner.class)) {
			runnerWith(ScriptedPort.throwing(new RuntimeException(SECRET_MESSAGE))).run(event);

			List<ILoggingEvent> failedLines = capture.events().stream()
					.filter(e -> e.getFormattedMessage().contains("journey.reason.failed")).toList();
			assertThat(failedLines).hasSize(1);
			assertThat(failedLines.get(0).getLevel()).isEqualTo(Level.WARN);
			assertThat(failedLines.get(0).getFormattedMessage()).contains("journeyId=" + JOURNEY_ID,
					"cause=PORT_ERROR", "elapsedMs=", "errorType=RuntimeException");
			for (ILoggingEvent logged : infoOrAbove(capture)) {
				assertThat(textOf(logged)).doesNotContain(SECRET_MESSAGE).doesNotContain(USER_ID)
						.doesNotContain(SESSION_ID);
			}
		}
	}

	@Test
	@DisplayName("AC-JR-A4 단위: BusinessException 이면 errorType 에 ErrorCode 이름이 함께 남는다")
	void warnsWithErrorCodeName() {
		try (LogCapture capture = LogCapture.of(ReasonGenerationRunner.class)) {
			runnerWith(ScriptedPort.throwing(new BusinessException(ErrorCode.LLM_CALL_FAILED))).run(event);

			List<ILoggingEvent> failedLines = capture.events().stream()
					.filter(e -> e.getFormattedMessage().contains("journey.reason.failed")).toList();
			assertThat(failedLines).hasSize(1);
			assertThat(failedLines.get(0).getFormattedMessage()).contains("cause=LLM_CALL_FAILED",
					"errorType=BusinessException", "LLM_CALL_FAILED");
		}
	}

	// ---- 호출자 타임아웃 (A6) ----

	@Test
	@DisplayName("AC-JR-A6 단위: 포트가 끝나지 않으면 짧은 타임아웃 뒤 TIMEOUT 으로 failReasons 하고, 포트 스레드는 인터럽트(취소)를 받는다")
	void cancelsHangingPortAndRecordsTimeout() throws InterruptedException {
		HangingPort port = new HangingPort();
		ReasonGenerationRunner runner = new ReasonGenerationRunner(port, journeyService, SHORT_TIMEOUT);
		try {
			assertTimeoutPreemptively(TEST_GUARD, () -> runner.run(event));

			assertThat(port.entered.await(LATCH_WAIT_SECONDS, TimeUnit.SECONDS)).as("포트가 호출되어야 한다").isTrue();
			verify(journeyService).failReasons(JOURNEY_ID, USER_ID, SESSION_ID, ReasonFailureCause.TIMEOUT);
			verify(journeyService, never()).updateReasons(any(), any());
			assertThat(port.interrupted.await(LATCH_WAIT_SECONDS, TimeUnit.SECONDS)).as("포트 스레드가 취소되어야 한다")
					.isTrue();
		}
		finally {
			port.release.countDown();
		}
	}

	@Test
	@DisplayName("AC-JR-A6 단위: 타임아웃 뒤에도 run 은 예외를 던지지 않고, 이후 같은 러너로 정상 포트 호출이 가능하다(자원 누수 없음)")
	void remainsUsableAfterTimeout() throws InterruptedException {
		HangingPort hanging = new HangingPort();
		ReasonGenerationRunner runner = new ReasonGenerationRunner(hanging, journeyService, SHORT_TIMEOUT);
		try {
			assertThatCode(() -> assertTimeoutPreemptively(TEST_GUARD, () -> runner.run(event)))
					.doesNotThrowAnyException();
			assertThat(hanging.interrupted.await(LATCH_WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();
			assertThatCode(() -> assertTimeoutPreemptively(TEST_GUARD, () -> runner.run(event)))
					.doesNotThrowAnyException();
		}
		finally {
			hanging.release.countDown();
		}
	}

	// ---- 인터럽트 ----

	@Test
	@DisplayName("AC-JR-A3 러너 스레드가 인터럽트되면 PORT_ERROR 로 failReasons 하고 인터럽트 플래그를 복원한다")
	void restoresInterruptFlagAndRecordsPortError() throws InterruptedException {
		HangingPort port = new HangingPort();
		ReasonGenerationRunner runner = new ReasonGenerationRunner(port, journeyService, LONG_TIMEOUT);
		AtomicBoolean flagRestored = new AtomicBoolean();
		AtomicReference<Throwable> thrown = new AtomicReference<>();
		Thread worker = new Thread(() -> {
			Thread.currentThread().interrupt();
			try {
				runner.run(event);
			}
			catch (Throwable t) {
				thrown.set(t);
			}
			flagRestored.set(Thread.currentThread().isInterrupted());
		});
		try {
			worker.start();
			worker.join(TimeUnit.SECONDS.toMillis(LATCH_WAIT_SECONDS));

			assertThat(worker.isAlive()).as("러너가 인터럽트 후 끝나야 한다").isFalse();
			assertThat(thrown.get()).isNull();
			assertThat(flagRestored.get()).isTrue();
			verify(journeyService).failReasons(JOURNEY_ID, USER_ID, SESSION_ID, ReasonFailureCause.PORT_ERROR);
			verify(journeyService, never()).updateReasons(any(), any());
		}
		finally {
			port.release.countDown();
		}
	}

	// ---- 스냅샷 → TimelineDto (A11) ----

	@Test
	@DisplayName("AC-JR-A11 toTimeline: departure·이동 분·추정 플래그·returnArrival 이 timing 값과 같다")
	void convertsHeaderFields() {
		TimelineDto timeline = ReasonGenerationRunner.toTimeline(SNAPSHOT);

		assertThat(timeline.departure()).isEqualTo(kst("08:00"));
		assertThat(timeline.originTravelMin()).isEqualTo(69);
		assertThat(timeline.originTravelEstimated()).isTrue();
		assertThat(timeline.returnTravelMin()).isEqualTo(69);
		assertThat(timeline.returnTravelEstimated()).isTrue();
		assertThat(timeline.returnArrival()).isEqualTo(kst("13:35"));
	}

	@Test
	@DisplayName("AC-JR-A11 toTimeline: 슬롯 3개의 13개 필드가 스냅샷 항목과 같다(point=GeoPointDto(lat,lng), stayMin=durationMin)")
	void convertsSlots() {
		TimelineDto timeline = ReasonGenerationRunner.toTimeline(SNAPSHOT);

		assertThat(timeline.slots()).hasSize(3);
		TimelineSlotDto first = timeline.slots().get(0);
		assertThat(first.seqNo()).isEqualTo(1);
		assertThat(first.placeRefId()).isEqualTo(900001L);
		assertThat(first.placeName()).isEqualTo("내장산 단풍길 탐방로(샘플)");
		assertThat(first.point().lat()).isEqualTo(35.489);
		assertThat(first.point().lng()).isEqualTo(126.889);
		assertThat(first.arrival()).isEqualTo(kst("09:09"));
		assertThat(first.departure()).isEqualTo(kst("10:39"));
		assertThat(first.stayMin()).isEqualTo(90);
		assertThat(first.travelToNextMin()).isEqualTo(3);
		assertThat(first.travelEstimated()).isTrue();
		for (int index = 0; index < 3; index++) {
			JourneyItemResponseDto item = SNAPSHOT.items().get(index);
			TimelineSlotDto slot = timeline.slots().get(index);
			assertThat(slot.seqNo()).isEqualTo(item.seqNo());
			assertThat(slot.placeType()).isEqualTo(item.placeType());
			assertThat(slot.placeRefId()).isEqualTo(item.placeRefId());
			assertThat(slot.placeName()).isEqualTo(item.placeName());
			assertThat(slot.category()).isEqualTo(item.category());
			assertThat(slot.point().lat()).isEqualTo(item.lat());
			assertThat(slot.point().lng()).isEqualTo(item.lng());
			assertThat(slot.arrival()).isEqualTo(item.arrivalTime());
			assertThat(slot.departure()).isEqualTo(item.departureTime());
			assertThat(slot.stayMin()).isEqualTo(item.durationMin());
			assertThat(slot.travelToNextMin()).isEqualTo(item.travelTimeToNextMin());
			assertThat(slot.travelEstimated()).isEqualTo(item.travelEstimated());
			assertThat(slot.source()).isEqualTo(item.source());
			assertThat(slot.sourceUrl()).isEqualTo(item.sourceUrl());
		}
		assertThat(timeline.slots().get(2).travelToNextMin()).isNull();
	}

	@Test
	@DisplayName("AC-JR-A11 엣지: returnArrivalTime 이 null 이면 마지막 슬롯의 departure 를 returnArrival 로 쓴다")
	void fallsBackToLastSlotDeparture() {
		JourneyTimingDto timing = SNAPSHOT.timing();
		JourneyTimingDto withoutReturnArrival = new JourneyTimingDto(timing.departureTime(), timing.originTravelMin(),
				timing.originTravelEstimated(), timing.returnTravelMin(), timing.returnTravelEstimated(), null);

		TimelineDto timeline = ReasonGenerationRunner.toTimeline(snapshotWith(withoutReturnArrival, SNAPSHOT.items()));

		assertThat(timeline.returnArrival()).isEqualTo(SNAPSHOT.items().get(2).departureTime());
	}

	@Test
	@DisplayName("AC-JR-A11 엣지: durationMin 이 null 이면 stayMin=0")
	void treatsNullDurationAsZeroStay() {
		JourneyItemResponseDto second = itemWith(SNAPSHOT.items().get(1), SNAPSHOT.items().get(1).arrivalTime(), null);

		TimelineDto timeline = ReasonGenerationRunner.toTimeline(
				snapshotWith(SNAPSHOT.timing(), itemsWithSecond(second)));

		assertThat(timeline.slots().get(1).stayMin()).isZero();
		assertThat(timeline.slots().get(0).stayMin()).isEqualTo(90);
	}

	static Stream<Arguments> unconvertibleSnapshots() {
		JourneyItemResponseDto second = SNAPSHOT.items().get(1);
		return Stream.of(
				Arguments.of("timing==null", snapshotWith(null, SNAPSHOT.items())),
				Arguments.of("items 비어 있음", snapshotWith(SNAPSHOT.timing(), List.of())),
				Arguments.of("항목 arrivalTime==null",
						snapshotWith(SNAPSHOT.timing(), itemsWithSecond(itemWith(second, null, 60)))));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("unconvertibleSnapshots")
	@DisplayName("AC-JR-A11 에러: timing 없음·항목 없음·필수 시각 null 이면 toTimeline 이 변환 불가로 예외를 던진다")
	void rejectsUnconvertibleSnapshot(String label, JourneyResponseDto snapshot) {
		assertThatThrownBy(() -> ReasonGenerationRunner.toTimeline(snapshot))
				.isInstanceOf(RuntimeException.class)
				.isNotInstanceOf(UnsupportedOperationException.class);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("unconvertibleSnapshots")
	@DisplayName("AC-JR-A11 에러: 변환 불가 스냅샷은 포트를 호출하지 않고 INVALID_TIMELINE 으로 failReasons 한다")
	void recordsInvalidTimelineWithoutCallingPort(String label, JourneyResponseDto snapshot) {
		ScriptedPort port = ScriptedPort.returning(allSlotReasons());

		assertThatCode(() -> runnerWith(port).run(eventOf(snapshot))).doesNotThrowAnyException();

		assertThat(port.calls()).isZero();
		verify(journeyService).failReasons(JOURNEY_ID, USER_ID, SESSION_ID, ReasonFailureCause.INVALID_TIMELINE);
		verify(journeyService, never()).updateReasons(any(), any());
	}

	// ---- 결과 정규화 (A14) ----

	private static final Set<Integer> KNOWN = Set.of(1, 2, 3);

	@Test
	@DisplayName("AC-JR-A14 정규화 상수: MAX_REASON_LENGTH 는 500 이다")
	void maxReasonLengthIsFiveHundred() {
		assertThat(ReasonGenerationRunner.MAX_REASON_LENGTH).isEqualTo(500);
	}

	@Test
	@DisplayName("AC-JR-A14 ① 스냅샷에 없는 seqNo 는 제외한다")
	void dropsUnknownSeqNos() {
		Map<Integer, String> map = ReasonGenerationRunner.toReasonMap(
				List.of(new ReasonResultDto(1, "하나"), new ReasonResultDto(99, "미지"), new ReasonResultDto(0, "영번")), KNOWN);

		assertThat(map).containsOnlyKeys(1).containsEntry(1, "하나");
	}

	@Test
	@DisplayName("AC-JR-A14 ② 앞뒤 공백은 strip 하고 공백뿐·빈 문자열(전각 공백 포함)은 제외한다")
	void stripsAndDropsBlankReasons() {
		Map<Integer, String> map = ReasonGenerationRunner.toReasonMap(
				List.of(new ReasonResultDto(1, "  앞뒤 공백 \n"), new ReasonResultDto(2, "   "),
						new ReasonResultDto(3, "　　")), KNOWN);

		assertThat(map).containsOnlyKeys(1).containsEntry(1, "앞뒤 공백");
	}

	@Test
	@DisplayName("AC-JR-A14 ③ 500자는 그대로 두고 501자는 앞 500자로 자른다")
	void truncatesAtFiveHundredCharacters() {
		String exactly = "가".repeat(500);
		String over = exactly + "나";

		Map<Integer, String> map = ReasonGenerationRunner.toReasonMap(
				List.of(new ReasonResultDto(1, exactly), new ReasonResultDto(2, over)), KNOWN);

		assertThat(map.get(1)).hasSize(500).isEqualTo(exactly);
		assertThat(map.get(2)).hasSize(500).isEqualTo(exactly);
	}

	@Test
	@DisplayName("AC-JR-A14 ④ 같은 seqNo 가 여럿이면 첫 값을 쓴다")
	void keepsFirstValueForDuplicateSeqNo() {
		Map<Integer, String> map = ReasonGenerationRunner.toReasonMap(
				List.of(new ReasonResultDto(1, "첫째"), new ReasonResultDto(1, "둘째"), new ReasonResultDto(2, "셋째")),
				KNOWN);

		assertThat(map).containsEntry(1, "첫째").containsEntry(2, "셋째").hasSize(2);
	}

	@Test
	@DisplayName("AC-JR-A14 ⑤ 남는 것이 없으면 빈 맵(러너가 EMPTY_RESULT 로 처리), 빈 입력도 같다")
	void returnsEmptyMapWhenNothingRemains() {
		assertThat(ReasonGenerationRunner.toReasonMap(List.of(new ReasonResultDto(99, "미지"),
				new ReasonResultDto(1, " ")), KNOWN)).isEmpty();
		assertThat(ReasonGenerationRunner.toReasonMap(List.of(), KNOWN)).isEmpty();
	}

	// ---- 저장 실패 (A15) ----

	@Test
	@DisplayName("AC-JR-A15 updateReasons 가 예외면 SAVE_FAILED 로 failReasons 하고 예외를 전파하지 않는다")
	void recordsSaveFailure() {
		doThrow(new IllegalStateException("DB 오류-비밀")).when(journeyService).updateReasons(any(), any());

		assertThatCode(() -> runnerWith(ScriptedPort.returning(allSlotReasons())).run(event))
				.doesNotThrowAnyException();

		verify(journeyService).updateReasons(any(), any());
		verify(journeyService).failReasons(JOURNEY_ID, USER_ID, SESSION_ID, ReasonFailureCause.SAVE_FAILED);
	}

	// ---- 이중 실패 비전파 (A16) ----

	static Stream<Arguments> failuresBeforeRecording() {
		return Stream.of(
				Arguments.of("포트 예외", ScriptedPort.throwing(new RuntimeException("포트"))),
				Arguments.of("빈 결과", ScriptedPort.returning(List.of())),
				Arguments.of("정상 결과(저장 실패)", ScriptedPort.returning(allSlotReasons())));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("failuresBeforeRecording")
	@DisplayName("AC-JR-A16 failReasons 도 예외여도 러너는 예외를 던지지 않고 WARN 만 남긴다(ERROR 없음)")
	void doesNotPropagateDoubleFailure(String label, ScriptedPort port) {
		doThrow(new IllegalStateException("저장 실패-비밀")).when(journeyService).updateReasons(any(), any());
		doThrow(new IllegalStateException("기록 실패-비밀")).when(journeyService)
				.failReasons(any(), any(), any(), any());
		try (LogCapture capture = LogCapture.of(ReasonGenerationRunner.class)) {
			assertThatCode(() -> runnerWith(port).run(event)).doesNotThrowAnyException();

			verify(journeyService).failReasons(any(), any(), any(), any());
			assertThat(warnings(capture)).isNotEmpty();
			assertThat(capture.events()).noneMatch(e -> e.getLevel() == Level.ERROR);
			for (ILoggingEvent logged : infoOrAbove(capture)) {
				assertThat(textOf(logged)).doesNotContain("비밀").doesNotContain(USER_ID).doesNotContain(SESSION_ID);
			}
		}
	}
}
