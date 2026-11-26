package com.npjourney.journey.recovery;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.npjourney.journey.dto.StalePendingJourneyDto;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.journey.service.ReasonFailureCause;
import com.npjourney.pipeline.orchestration.LogCapture;
import java.lang.reflect.Method;
import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.Arrays;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.scheduling.annotation.Async;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * 기동 시 PENDING 정리기(AC-MG-S6·S7·S8·S10 단위). JourneyService 는 mock, 시계는 Clock.fixed 다. Spring 없음.
 * 정리 대상 조회는 journeyService.findStalePendingReasons(cutoff), 건별 FAILED 처리는 failEditedReasons 를 쓴다
 * (failReasons 의 편집 이력 가드는 정리기에 적용하지 않는다).
 */
@DisplayName("StalePendingReasonSweeper (Spring 없음: JourneyService mock, Clock.fixed)")
class StalePendingReasonSweeperTest {

	private static final Instant NOW = Instant.parse("2026-10-18T03:00:00Z");
	private static final UUID FIRST = UUID.fromString("00000000-0000-4000-8000-000000000001");
	private static final UUID SECOND = UUID.fromString("00000000-0000-4000-8000-000000000002");
	private static final UUID THIRD = UUID.fromString("00000000-0000-4000-8000-000000000003");
	private static final String SECRET_MESSAGE = "비밀-예외-메시지-91ac";

	private JourneyService journeyService;
	private StalePendingReasonSweeper sweeper;

	@BeforeEach
	void setUp() {
		journeyService = mock(JourneyService.class);
		sweeper = new StalePendingReasonSweeper(journeyService, Clock.fixed(NOW, ZoneOffset.UTC));
	}

	private void givenStale(StalePendingJourneyDto... journeys) {
		given(journeyService.findStalePendingReasons(any())).willReturn(List.of(journeys));
	}

	private static StalePendingJourneyDto dto(UUID id) {
		return new StalePendingJourneyDto(id, "user-" + id.toString().substring(31), "session-" + id.toString().substring(31));
	}

	// ---- S8: 시계 ----

	@Test
	@DisplayName("AC-MG-S8 STALE_PENDING_MIN 은 5 이고, cutoff = Clock.fixed(T) - 5분 을 findStalePendingReasons 에 넘긴다")
	void cutoffIsFiveMinutesBeforeTheClock() {
		givenStale();

		sweeper.sweep();

		ArgumentCaptor<OffsetDateTime> cutoff = ArgumentCaptor.forClass(OffsetDateTime.class);
		verify(journeyService, times(1)).findStalePendingReasons(cutoff.capture());
		assertThat(StalePendingReasonSweeper.STALE_PENDING_MIN).isEqualTo(5);
		assertThat(cutoff.getValue().toInstant()).isEqualTo(NOW.minusSeconds(5 * 60));
	}

	@Test
	@DisplayName("AC-MG-S8 시계를 바꾸면 cutoff 도 따라간다(결정론: 같은 시계 → 같은 cutoff)")
	void cutoffFollowsTheInjectedClock() {
		Instant later = Instant.parse("2027-01-02T10:30:00Z");
		StalePendingReasonSweeper other = new StalePendingReasonSweeper(journeyService, Clock.fixed(later, ZoneOffset.UTC));
		givenStale();

		other.sweep();
		other.sweep();

		ArgumentCaptor<OffsetDateTime> cutoff = ArgumentCaptor.forClass(OffsetDateTime.class);
		verify(journeyService, times(2)).findStalePendingReasons(cutoff.capture());
		assertThat(cutoff.getAllValues()).allSatisfy(value -> assertThat(value.toInstant())
				.isEqualTo(later.minusSeconds(5 * 60)));
	}

	// ---- 정상 처리 ----

	@Test
	@DisplayName("AC-MG-S1 조회된 건마다 failEditedReasons(journeyId, userId, sessionId, STALE_PENDING) 를 한 번씩 부르고 처리 건수를 돌려준다")
	void failsEveryStaleJourneyOnceWithTheStalePendingCause() {
		givenStale(dto(FIRST), dto(SECOND));

		int swept = sweeper.sweep();

		assertThat(swept).isEqualTo(2);
		verify(journeyService, times(1)).failEditedReasons(FIRST, dto(FIRST).userIdOrNull(), dto(FIRST).sessionIdOrNull(),
				ReasonFailureCause.STALE_PENDING);
		verify(journeyService, times(1)).failEditedReasons(SECOND, dto(SECOND).userIdOrNull(),
				dto(SECOND).sessionIdOrNull(), ReasonFailureCause.STALE_PENDING);
		verify(journeyService, never()).failReasons(any(), any(), any(), any());
	}

	@Test
	@DisplayName("AC-MG-S9 소유자·세션이 null 인 대상도 null 그대로 failEditedReasons 에 넘긴다")
	void passesNullOwnerAndSessionThrough() {
		givenStale(new StalePendingJourneyDto(FIRST, null, null));

		int swept = sweeper.sweep();

		assertThat(swept).isEqualTo(1);
		verify(journeyService).failEditedReasons(FIRST, null, null, ReasonFailureCause.STALE_PENDING);
	}

	@Test
	@DisplayName("AC-MG-S1 정리할 대상이 없으면 0 을 돌려주고 failEditedReasons 를 부르지 않는다")
	void nothingToSweepReturnsZero() {
		givenStale();

		assertThat(sweeper.sweep()).isZero();

		verify(journeyService, never()).failEditedReasons(any(), any(), any(), any());
	}

	// ---- S7: 격리 ----

	@Test
	@DisplayName("AC-MG-S7 한 건의 failEditedReasons 가 예외를 던져도 나머지는 계속 처리하고 sweep() 은 예외를 던지지 않는다(처리 건수에는 성공한 건만)")
	void oneFailureDoesNotStopTheOthers() {
		givenStale(dto(FIRST), dto(SECOND), dto(THIRD));
		doThrow(new IllegalStateException(SECRET_MESSAGE)).when(journeyService).failEditedReasons(eq(SECOND), any(), any(),
				any());

		int[] swept = new int[1];
		assertThatCode(() -> swept[0] = sweeper.sweep()).doesNotThrowAnyException();

		verify(journeyService).failEditedReasons(eq(FIRST), any(), any(), eq(ReasonFailureCause.STALE_PENDING));
		verify(journeyService).failEditedReasons(eq(SECOND), any(), any(), eq(ReasonFailureCause.STALE_PENDING));
		verify(journeyService).failEditedReasons(eq(THIRD), any(), any(), eq(ReasonFailureCause.STALE_PENDING));
		assertThat(swept[0]).as("FAILED 로 바꾼 건수: 실패한 1건은 제외").isEqualTo(2);
	}

	@Test
	@DisplayName("AC-MG-S7 조회 자체가 실패해도 sweep()·onApplicationReady() 는 예외를 던지지 않고(기동을 막지 않는다) 0 건 처리다")
	void lookupFailureDoesNotBlockStartup() {
		given(journeyService.findStalePendingReasons(any())).willThrow(new IllegalStateException(SECRET_MESSAGE));

		assertThatCode(() -> assertThat(sweeper.sweep()).isZero()).doesNotThrowAnyException();
		assertThatCode(sweeper::onApplicationReady).doesNotThrowAnyException();

		verify(journeyService, never()).failEditedReasons(any(), any(), any(), any());
	}

	// ---- S6: 실행 시점 ----

	@Test
	@DisplayName("AC-MG-S6 onApplicationReady() 는 sweep() 을 정확히 1회 실행한다")
	void applicationReadyRunsSweepOnce() {
		givenStale();
		StalePendingReasonSweeper spied = spy(sweeper);

		spied.onApplicationReady();

		verify(spied, times(1)).sweep();
		verify(journeyService, times(1)).findStalePendingReasons(any());
	}

	@Test
	@DisplayName("AC-MG-S6 리스너 메서드는 @EventListener(ApplicationReadyEvent) 이고 이 클래스는 @TransactionalEventListener·@Async 를 쓰지 않는다")
	void listenerIsAPlainEventListenerOnApplicationReady() throws NoSuchMethodException {
		Method listener = StalePendingReasonSweeper.class.getDeclaredMethod("onApplicationReady");

		EventListener annotation = AnnotatedElementUtils.findMergedAnnotation(listener, EventListener.class);

		assertThat(annotation).isNotNull();
		assertThat(annotation.classes()).containsExactly(ApplicationReadyEvent.class);
		assertThat(Arrays.stream(StalePendingReasonSweeper.class.getDeclaredMethods()))
				.noneMatch(method -> method.isAnnotationPresent(TransactionalEventListener.class)
						|| method.isAnnotationPresent(Async.class));
		assertThat(StalePendingReasonSweeper.class.isAnnotationPresent(Async.class)).isFalse();
	}

	// ---- S10: 로그 ----

	private static boolean hasAll(ILoggingEvent event, String... fragments) {
		String message = event.getFormattedMessage();
		return Arrays.stream(fragments).allMatch(message::contains);
	}

	@Test
	@DisplayName("AC-MG-S10 건별 WARN 'journey.reason.failed journeyId=… cause=STALE_PENDING source=startup_sweep' 와 요약 INFO 'journey.reason.stale_swept count=2 staleMin=5 cutoff=…' 를 남긴다")
	void logsPerJourneyWarnAndSummaryInfo() {
		givenStale(dto(FIRST), dto(SECOND));

		try (LogCapture logs = LogCapture.root()) {
			sweeper.sweep();

			List<ILoggingEvent> perJourney = logs.events().stream()
					.filter(event -> hasAll(event, "journey.reason.failed", "cause=STALE_PENDING", "source=startup_sweep"))
					.toList();
			assertThat(perJourney).hasSize(2).allMatch(event -> event.getLevel() == Level.WARN);
			assertThat(perJourney).anyMatch(event -> hasAll(event, "journeyId=" + FIRST));
			assertThat(perJourney).anyMatch(event -> hasAll(event, "journeyId=" + SECOND));
			List<ILoggingEvent> summary = logs.events().stream()
					.filter(event -> hasAll(event, "journey.reason.stale_swept", "count=2", "staleMin=5", "cutoff="))
					.toList();
			assertThat(summary).hasSize(1).allMatch(event -> event.getLevel() == Level.INFO);
		}
	}

	@Test
	@DisplayName("AC-MG-S10 대상이 0건이어도 요약 INFO 한 줄(count=0)이 남고 건별 WARN 은 없다")
	void logsSummaryEvenWhenNothingWasSwept() {
		givenStale();

		try (LogCapture logs = LogCapture.root()) {
			sweeper.sweep();

			assertThat(logs.events()).filteredOn(event -> hasAll(event, "journey.reason.stale_swept", "count=0",
					"staleMin=5")).hasSize(1);
			assertThat(logs.events()).noneMatch(event -> hasAll(event, "journey.reason.failed"));
		}
	}

	@Test
	@DisplayName("AC-MG-S10 건별 기록 실패는 WARN 'journey.reason.record_failed … errorType=…' 이고 예외 메시지·사용자 식별 값은 로그에 없다")
	void failureLogsHaveNoMessageOrIdentifiers() {
		StalePendingJourneyDto target = dto(FIRST);
		givenStale(target);
		doThrow(new IllegalStateException(SECRET_MESSAGE)).when(journeyService).failEditedReasons(any(), any(), any(),
				any());

		try (LogCapture logs = LogCapture.root()) {
			sweeper.sweep();

			assertThat(logs.events()).anyMatch(event -> event.getLevel() == Level.WARN
					&& hasAll(event, "journey.reason.record_failed", "journeyId=" + FIRST, "cause=STALE_PENDING",
							"errorType=IllegalStateException"));
			assertThat(logs.fullTexts()).noneMatch(text -> text.contains(SECRET_MESSAGE))
					.noneMatch(text -> text.contains(target.userIdOrNull()))
					.noneMatch(text -> text.contains(target.sessionIdOrNull()));
		}
	}

	@Test
	@DisplayName("AC-MG-S10 정상 처리 로그에도 사용자 id·세션 id 가 없다")
	void successLogsHaveNoIdentifiers() {
		StalePendingJourneyDto target = dto(FIRST);
		givenStale(target);

		try (LogCapture logs = LogCapture.root()) {
			sweeper.sweep();

			assertThat(logs.fullTexts()).noneMatch(text -> text.contains(target.userIdOrNull()))
					.noneMatch(text -> text.contains(target.sessionIdOrNull()));
		}
	}
}
