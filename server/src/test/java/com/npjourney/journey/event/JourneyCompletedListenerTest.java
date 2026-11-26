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
import static org.mockito.Mockito.when;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.npjourney.journey.service.JourneyCompletedEvent;
import com.npjourney.journey.service.JourneyCreatedEvent;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.journey.service.ProfilePromotionService;
import com.npjourney.pipeline.orchestration.LogCapture;
import com.npjourney.pipeline.orchestration.OrchestrationFixtures;
import java.lang.reflect.Constructor;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.dao.DataIntegrityViolationException;

/**
 * 종료 이벤트 리스너 메서드(AC-MG-P21, P18 단위 부분). 이벤트에만 반응하고 promote 를 1회 부르며, 어떤 RuntimeException
 * 도 밖으로 던지지 않고 WARN 한 줄(예외 클래스 단순명만)을 남긴다. 러너·서비스는 Mockito mock 이다.
 */
@DisplayName("JourneyCreatedEventListener.onJourneyCompleted (Spring 없음: mock)")
class JourneyCompletedListenerTest {

	private static final String SECRET_MESSAGE = "승격-실패-비밀-메시지-91c2";
	private static final String FAILED_LOG = "journey.profile_promotion.failed";
	private static final String APPLIED_LOG = "journey.profile_promotion.applied";

	private ReasonGenerationRunner runner;
	private JourneyService journeyService;
	private ProfilePromotionService promotionService;
	private JourneyCreatedEventListener listener;
	private JourneyCompletedEvent event;

	@BeforeEach
	void setUp() {
		runner = mock(ReasonGenerationRunner.class);
		journeyService = mock(JourneyService.class);
		promotionService = mock(ProfilePromotionService.class);
		listener = new JourneyCreatedEventListener(runner, journeyService, promotionService);
		event = new JourneyCompletedEvent(JOURNEY_ID, USER_ID);
	}

	private static List<ILoggingEvent> warnings(LogCapture logs) {
		return logs.events().stream().filter(entry -> entry.getLevel() == Level.WARN).toList();
	}

	// ---- 호출 조건 ----

	@Test
	@DisplayName("AC-MG-P21 JourneyCompletedEvent 를 받으면 promote(event.userId()) 를 정확히 1회 호출한다")
	void callsPromoteOnceWithTheOwner() {
		listener.onJourneyCompleted(event);

		verify(promotionService, times(1)).promote(USER_ID);
	}

	@Test
	@DisplayName("AC-MG-P21 종료 이벤트는 Step E 러너와 JourneyService 를 건드리지 않는다")
	void doesNotTouchTheStepERunnerOrJourneyService() {
		listener.onJourneyCompleted(event);

		verifyNoInteractions(runner, journeyService);
	}

	@Test
	@DisplayName("AC-MG-P21 JourneyCreatedEvent 에는 승격을 호출하지 않는다(리스너는 종료 이벤트에만 반응)")
	void createdEventDoesNotPromote() {
		JourneyCreatedEvent created = new JourneyCreatedEvent(JOURNEY_ID, USER_ID, SESSION_ID,
				OrchestrationFixtures.contractLikeResponse());

		listener.onJourneyCreated(created);

		verifyNoInteractions(promotionService);
	}

	@Test
	@DisplayName("AC-MG-P21 onJourneyCompleted 의 매개변수는 JourneyCompletedEvent 하나다")
	void listensToTheCompletedEventOnly() {
		long matching = Arrays.stream(JourneyCreatedEventListener.class.getDeclaredMethods())
				.filter(method -> method.getName().equals("onJourneyCompleted"))
				.filter(method -> Arrays.equals(method.getParameterTypes(), new Class<?>[] {JourneyCompletedEvent.class}))
				.count();

		assertThat(matching).isEqualTo(1);
	}

	// ---- 생성자 ----

	@Test
	@DisplayName("AC-MG-P21 생성자는 둘이다: @Autowired 3인자(러너, 서비스, 승격 서비스)와 기존 2인자(기존 테스트 호환)")
	void hasTheAutowiredThreeArgumentAndTheLegacyTwoArgumentConstructors() {
		Constructor<?>[] constructors = JourneyCreatedEventListener.class.getConstructors();
		List<Constructor<?>> autowired = Arrays.stream(constructors)
				.filter(constructor -> constructor.isAnnotationPresent(Autowired.class)).toList();

		assertThat(constructors).hasSize(2);
		assertThat(autowired).hasSize(1);
		assertThat(autowired.get(0).getParameterTypes()).containsExactly(ReasonGenerationRunner.class,
				JourneyService.class, ProfilePromotionService.class);
		assertThat(Arrays.stream(constructors).filter(constructor -> constructor.getParameterCount() == 2)).hasSize(1);
	}

	// ---- 실패 격리 ----

	static Stream<Arguments> failures() {
		return Stream.of(
				Arguments.of("IllegalStateException", new IllegalStateException(SECRET_MESSAGE)),
				Arguments.of("DataIntegrityViolationException", new DataIntegrityViolationException(SECRET_MESSAGE)),
				Arguments.of("NullPointerException", new NullPointerException(SECRET_MESSAGE)));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("failures")
	@DisplayName("AC-MG-P18 promote 가 어떤 RuntimeException 을 던져도 리스너는 던지지 않고, WARN 한 줄에 journeyId 와 예외 클래스 단순명만 남긴다(메시지·userId 없음)")
	void promotionFailureIsSwallowedWithAWarning(String simpleName, RuntimeException failure) {
		doThrow(failure).when(promotionService).promote(USER_ID);

		try (LogCapture logs = LogCapture.of(JourneyCreatedEventListener.class)) {
			assertThatCode(() -> listener.onJourneyCompleted(event)).doesNotThrowAnyException();

			List<ILoggingEvent> warnings = warnings(logs);
			assertThat(warnings).hasSize(1);
			assertThat(warnings.get(0).getFormattedMessage())
					.isEqualTo(FAILED_LOG + " journeyId=" + JOURNEY_ID + " errorType=" + simpleName);
			for (String text : logs.fullTexts().stream().filter(line -> line.contains(FAILED_LOG)).toList()) {
				assertThat(text).doesNotContain(SECRET_MESSAGE).doesNotContain(USER_ID);
			}
		}
	}

	@Test
	@DisplayName("AC-MG-P21 승격 서비스 없이 만든 2인자 경로에서 종료 이벤트가 와도 예외를 던지지 않고 WARN 을 남긴다(IllegalStateException)")
	void legacyTwoArgumentPathDoesNotThrow() {
		JourneyCreatedEventListener legacy = new JourneyCreatedEventListener(runner, journeyService);

		try (LogCapture logs = LogCapture.of(JourneyCreatedEventListener.class)) {
			assertThatCode(() -> legacy.onJourneyCompleted(event)).doesNotThrowAnyException();

			assertThat(warnings(logs)).hasSize(1);
			assertThat(warnings(logs).get(0).getFormattedMessage())
					.startsWith(FAILED_LOG + " journeyId=" + JOURNEY_ID + " errorType=IllegalStateException");
		}
	}

	// ---- 성공 로그 ----

	@Test
	@DisplayName("AC-MG-P21 프로필에 반영됐을 때만(true) INFO journey.profile_promotion.applied journeyId=… 를 남기고 WARN 은 없다")
	void logsInfoOnlyWhenTheProfileChanged() {
		when(promotionService.promote(USER_ID)).thenReturn(true);

		try (LogCapture logs = LogCapture.of(JourneyCreatedEventListener.class)) {
			listener.onJourneyCompleted(event);

			List<ILoggingEvent> applied = logs.events().stream()
					.filter(entry -> entry.getFormattedMessage().contains(APPLIED_LOG)).toList();
			assertThat(applied).hasSize(1);
			assertThat(applied.get(0).getLevel()).isEqualTo(Level.INFO);
			assertThat(applied.get(0).getFormattedMessage()).isEqualTo(APPLIED_LOG + " journeyId=" + JOURNEY_ID);
			assertThat(warnings(logs)).isEmpty();
			assertThat(logs.fullTexts()).noneMatch(line -> line.contains(USER_ID));
		}
	}

	@Test
	@DisplayName("AC-MG-P21 변화가 없으면(false) 성공 INFO 도 WARN 도 남기지 않는다")
	void staysQuietWhenNothingChanged() {
		when(promotionService.promote(USER_ID)).thenReturn(false);

		try (LogCapture logs = LogCapture.of(JourneyCreatedEventListener.class)) {
			listener.onJourneyCompleted(event);

			assertThat(logs.fullTexts()).noneMatch(line -> line.contains(APPLIED_LOG) || line.contains(FAILED_LOG));
			assertThat(warnings(logs)).isEmpty();
		}
	}
}
