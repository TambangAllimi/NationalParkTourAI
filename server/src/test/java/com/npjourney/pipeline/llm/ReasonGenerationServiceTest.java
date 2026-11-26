package com.npjourney.pipeline.llm;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.Logger;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.npjourney.common.enums.Difficulty;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.ReasonResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.orchestration.LogCapture;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.function.IntFunction;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

/**
 * Step E 서비스(AC-RE-A1·A3·A4·A6·A7·A10·A11, C1~C4, D1~D7, L1·L2). LlmClient 는 mock, 시간은 MutableClock.
 * Spring 없음. 응답은 호출 순서(= 슬롯 위치, 순차 호출)로 정한다.
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("ReasonGenerationService 슬롯별 생성·부분 성공·시간 예산")
class ReasonGenerationServiceTest {

	private static final Duration CALLER_TIMEOUT = Duration.ofSeconds(30);
	private static final TimelineDto NAEJANG = ReasonFixtures.NAEJANG;
	private static final String NEUTRAL = ReasonFixtures.reasonBody(ReasonFixtures.NEUTRAL_REASON);
	private static final String OK = ReasonFixtures.reasonBody(ReasonFixtures.OK_REASON);
	private static final String BLOCKED = ReasonFixtures.reasonBody(ReasonFixtures.BLOCKED_REASON);
	private static final String EMPTY_ARRAY = "[]";

	@Mock
	private LlmClient llmClient;

	private MutableClock clock;
	private ReasonGenerationService service;

	@BeforeEach
	void setUp() {
		clock = MutableClock.startingAt("2026-11-07T00:00:00Z");
		service = serviceWithTimeout(CALLER_TIMEOUT);
	}

	@AfterEach
	void clearInterruptFlag() {
		Thread.interrupted();
	}

	private ReasonGenerationService serviceWithTimeout(Duration callerTimeout) {
		return new ReasonGenerationService(llmClient, LlmProperties.defaults(), clock, callerTimeout);
	}

	/** 호출 순서(0부터)별 응답. 응답 전에 clock 을 step 만큼 진행한다(Duration.ZERO 면 그대로). */
	private void respondByCall(Duration step, IntFunction<String> bodyForCall) {
		AtomicInteger calls = new AtomicInteger();
		given(llmClient.complete(any(), any(), any())).willAnswer(invocation -> {
			int call = calls.getAndIncrement();
			clock.advance(step);
			return bodyForCall.apply(call);
		});
	}

	private void respond(String... bodies) {
		respondByCall(Duration.ZERO, call -> bodies[call]);
	}

	/** NAEJANG 기본 응답: 2번 슬롯만 OK_REASON(숫자 60), 나머지는 숫자 없는 문장. */
	private void respondNaejangDefault() {
		respond(NEUTRAL, OK, NEUTRAL, NEUTRAL, NEUTRAL);
	}

	private List<String> capturedPrompts(int expectedCalls) {
		ArgumentCaptor<String> prompts = ArgumentCaptor.forClass(String.class);
		verify(llmClient, times(expectedCalls)).complete(eq(LlmStep.REASON_GENERATION),
				eq(ReasonPrompts.SYSTEM_PROMPT), prompts.capture());
		return prompts.getAllValues();
	}

	private static List<Integer> seqNos(List<ReasonResultDto> results) {
		return results.stream().map(ReasonResultDto::seqNo).toList();
	}

	private static void assertLlmCallFailed(Throwable thrown) {
		assertThat(thrown).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.LLM_CALL_FAILED));
	}

	private static TimelineDto naejangWithSlot(int index, TimelineSlotDto replacement) {
		List<TimelineSlotDto> slots = new ArrayList<>(NAEJANG.slots());
		slots.set(index, replacement);
		return ReasonFixtures.timeline(slots);
	}

	// ================= A. 사실 프롬프트

	@Test
	@DisplayName("AC-RE-A1 NAEJANG 5슬롯 → 결과 5개(seqNo 1~5 순서, 응답 문장 그대로), REASON_GENERATION·SYSTEM_PROMPT 로 5회, user 프롬프트 모두 다름")
	void generatesReasonForEverySlot() {
		respondNaejangDefault();

		List<ReasonResultDto> results = service.generate(NAEJANG, List.of());

		assertThat(results).containsExactly(new ReasonResultDto(1, ReasonFixtures.NEUTRAL_REASON),
				new ReasonResultDto(2, ReasonFixtures.OK_REASON), new ReasonResultDto(3, ReasonFixtures.NEUTRAL_REASON),
				new ReasonResultDto(4, ReasonFixtures.NEUTRAL_REASON),
				new ReasonResultDto(5, ReasonFixtures.NEUTRAL_REASON));
		List<String> prompts = capturedPrompts(5);
		assertThat(prompts).doesNotHaveDuplicates();
		assertThat(prompts.get(1)).isEqualTo(ReasonFixtures.NAEJANG_PROMPT_2);
	}

	@Test
	@DisplayName("AC-RE-A3 후보 [COURSE_101] → 1번 프롬프트에 코스 난이도·소요시간, 2~5번에는 '코스' 줄 없음")
	void matchingCandidateAddsCourseLines() {
		respondNaejangDefault();

		service.generate(NAEJANG, List.of(ReasonFixtures.COURSE_101));

		List<String> prompts = capturedPrompts(5);
		assertThat(prompts.get(0)).isEqualTo(ReasonFixtures.NAEJANG_PROMPT_1_WITH_COURSE)
				.contains("코스 난이도: 쉬움").contains("코스 소요시간: 90분");
		assertThat(prompts.subList(1, 5)).allSatisfy(prompt -> assertThat(prompt).doesNotContain("코스"));
	}

	@Test
	@DisplayName("AC-RE-A3 같은 ID·다른 타입 후보 (LOCAL_POI, 101) 은 매칭되지 않는다 → 1번에 '코스' 줄 없음")
	void candidateWithOtherTypeDoesNotMatch() {
		respondNaejangDefault();

		service.generate(NAEJANG, List.of(ReasonFixtures.course(PlaceType.LOCAL_POI, 101L, Difficulty.EASY, 90)));

		assertThat(capturedPrompts(5)).allSatisfy(prompt -> assertThat(prompt).doesNotContain("코스"));
	}

	@Test
	@DisplayName("AC-RE-A3 같은 키 후보 2개(EASY, HARD 순) → 첫 원소 '쉬움'")
	void duplicateCandidateKeyUsesFirst() {
		respondNaejangDefault();
		PlaceCandidateDto hard = ReasonFixtures.course(PlaceType.PARK_COURSE, 101L, Difficulty.HARD, 90);

		service.generate(NAEJANG, List.of(ReasonFixtures.COURSE_101, hard));

		assertThat(capturedPrompts(5).get(0)).contains("코스 난이도: 쉬움").doesNotContain("어려움");
	}

	@Test
	@DisplayName("AC-RE-A4 후보 없음 → 어떤 프롬프트에도 코스 난이도·코스 소요시간 줄이 없다")
	void noCandidatesNoCourseLines() {
		respondNaejangDefault();

		service.generate(NAEJANG, List.of());

		assertThat(capturedPrompts(5)).allSatisfy(prompt -> assertThat(prompt).doesNotContain("코스 난이도")
				.doesNotContain("코스 소요시간"));
	}

	@Test
	@DisplayName("AC-RE-A4 후보 difficulty=null, durationMin=90 → 소요시간 줄만")
	void candidateWithoutDifficultyAddsDurationOnly() {
		respondNaejangDefault();

		service.generate(NAEJANG, List.of(ReasonFixtures.course(PlaceType.PARK_COURSE, 101L, null, 90)));

		assertThat(capturedPrompts(5).get(0)).contains("코스 소요시간: 90분").doesNotContain("코스 난이도");
	}

	@Test
	@DisplayName("AC-RE-A4 후보 durationMin=0 → 소요시간 줄 없음(난이도 줄은 있음)")
	void candidateWithZeroDurationOmitsDurationLine() {
		respondNaejangDefault();

		service.generate(NAEJANG, List.of(ReasonFixtures.course(PlaceType.PARK_COURSE, 101L, Difficulty.EASY, 0)));

		assertThat(capturedPrompts(5).get(0)).contains("코스 난이도: 쉬움").doesNotContain("코스 소요시간");
	}

	@Test
	@DisplayName("AC-RE-A4 후보 durationMin=null → 소요시간 줄 없음(난이도 줄은 있음)")
	void candidateWithNullDurationOmitsDurationLine() {
		respondNaejangDefault();

		service.generate(NAEJANG,
				List.of(ReasonFixtures.course(PlaceType.PARK_COURSE, 101L, Difficulty.EASY, null)));

		assertThat(capturedPrompts(5).get(0)).contains("코스 난이도: 쉬움").doesNotContain("코스 소요시간");
	}

	@Test
	@DisplayName("AC-RE-A6 서비스 경유: 3번(근사치 이동)은 '약 8분', stayMin=0 슬롯은 머무는 시간 줄 없음")
	void serviceBuildsLineConditionsPerSlot() {
		respondNaejangDefault();
		TimelineDto timeline = naejangWithSlot(3, ReasonFixtures.withStayAndTravel(NAEJANG.slots().get(3), 0, 10));

		service.generate(timeline, List.of());

		List<String> prompts = capturedPrompts(5);
		assertThat(prompts.get(2)).isEqualTo(ReasonFixtures.NAEJANG_PROMPT_3);
		assertThat(prompts.get(3)).doesNotContain("머무는 시간").contains("다음 장소까지 이동: 10분");
		assertThat(prompts.get(4)).isEqualTo(ReasonFixtures.NAEJANG_PROMPT_5);
	}

	@Test
	@DisplayName("AC-RE-A7 슬롯 1개 → '1곳 중 1번째'·'이전 장소: 없음(첫 방문지)'·'다음 장소: 없음(마지막 방문지)', 호출 1회")
	void singleSlotTimeline() {
		respond(NEUTRAL);
		TimelineSlotDto only = ReasonFixtures.withStayAndTravel(NAEJANG.slots().get(0), 90, null);

		List<ReasonResultDto> results = service.generate(ReasonFixtures.timeline(List.of(only)), List.of());

		assertThat(seqNos(results)).containsExactly(1);
		assertThat(capturedPrompts(1)).singleElement().satisfies(prompt -> assertThat(prompt)
				.contains("일정 순서: 1곳 중 1번째").contains("이전 장소: 없음(첫 방문지)")
				.contains("다음 장소: 없음(마지막 방문지)"));
	}

	@Test
	@DisplayName("AC-RE-A10 같은 인자로 2회 → 결과 equals, 캡처한 user 프롬프트 목록이 같다")
	void deterministicForSameInput() {
		respondByCall(Duration.ZERO, call -> call % 5 == 1 ? OK : NEUTRAL);

		List<ReasonResultDto> first = service.generate(NAEJANG, List.of(ReasonFixtures.COURSE_101));
		List<ReasonResultDto> second = service.generate(NAEJANG, List.of(ReasonFixtures.COURSE_101));

		assertThat(second).isEqualTo(first).hasSize(5);
		List<String> prompts = capturedPrompts(10);
		assertThat(prompts.subList(5, 10)).isEqualTo(prompts.subList(0, 5));
	}

	@Test
	@DisplayName("AC-RE-A11 반환 목록은 불변(add → UnsupportedOperationException)이고 모든 reason 이 비어 있지 않다")
	void resultIsImmutableWithNonBlankReasons() {
		respondNaejangDefault();

		List<ReasonResultDto> results = service.generate(NAEJANG, List.of());

		assertThat(results).isNotEmpty()
				.allSatisfy(result -> assertThat(result.reason()).isNotNull().isNotBlank());
		assertThatThrownBy(() -> results.add(new ReasonResultDto(9, "추가")))
				.isInstanceOf(UnsupportedOperationException.class);
	}

	// ================= C. 부분 성공 · 빈 입력

	@Test
	@DisplayName("AC-RE-C1 3번 잘린 JSON·4번 금지어 → seqNo [1,2,5], 폐기 후에도 계속 호출(정확히 5회)")
	void discardedSlotsAreSkipped() {
		respond(NEUTRAL, OK, ReasonFixtures.TRUNCATED_BODY, BLOCKED, NEUTRAL);

		List<ReasonResultDto> results = service.generate(NAEJANG, List.of());

		assertThat(seqNos(results)).containsExactly(1, 2, 5);
		capturedPrompts(5);
	}

	@Test
	@DisplayName("AC-RE-C2 모든 응답이 \"[]\" → 예외 없이 빈 목록(null 아님), 호출 5회")
	void allDiscardedReturnsEmptyList() {
		respondByCall(Duration.ZERO, call -> EMPTY_ARRAY);

		List<ReasonResultDto> results = service.generate(NAEJANG, List.of());

		assertThat(results).isNotNull().isEmpty();
		capturedPrompts(5);
	}

	@Test
	@DisplayName("AC-RE-C3 빈 타임라인 → 빈 목록(null 아님), LLM 호출 없음")
	void emptyTimelineSkipsLlm() {
		List<ReasonResultDto> results = service.generate(ReasonFixtures.timeline(List.of()), List.of());

		assertThat(results).isNotNull().isEmpty();
		verifyNoInteractions(llmClient);
	}

	@Test
	@DisplayName("AC-RE-C4 timeline·candidates null → NullPointerException, LLM 호출 없음")
	void nullArgumentsRejected() {
		assertThatThrownBy(() -> service.generate(null, List.of())).isInstanceOf(NullPointerException.class);
		assertThatThrownBy(() -> service.generate(NAEJANG, null)).isInstanceOf(NullPointerException.class);
		verifyNoInteractions(llmClient);
	}

	// ================= D. 실패 · 시간 예산

	@Test
	@DisplayName("AC-RE-D1 첫 호출 LLM_CALL_FAILED → 같은 인스턴스를 던지고 호출 1회")
	void firstCallFailureRethrowsSameInstance() {
		BusinessException failure = new BusinessException(ErrorCode.LLM_CALL_FAILED);
		given(llmClient.complete(any(), any(), any())).willThrow(failure);

		Throwable thrown = catchThrowable(() -> service.generate(NAEJANG, List.of()));

		assertThat(thrown).isSameAs(failure);
		capturedPrompts(1);
	}

	@Test
	@DisplayName("AC-RE-D2 3번에서 LLM_CALL_FAILED → 예외 없이 seqNo [1,2], 호출 3회(4·5번 호출 안 함)")
	void midwayFailureStopsAndReturnsPartial() {
		given(llmClient.complete(any(), any(), any())).willReturn(NEUTRAL, OK)
				.willThrow(new BusinessException(ErrorCode.LLM_CALL_FAILED));

		List<ReasonResultDto> results = service.generate(NAEJANG, List.of());

		assertThat(seqNos(results)).containsExactly(1, 2);
		capturedPrompts(3);
	}

	@Test
	@DisplayName("AC-RE-D3 응답마다 7초 → 경과 14초에서 14+15>28 로 중단, seqNo [1,2], 호출 2회")
	void budgetStopsAfterSevenSecondCalls() {
		respondByCall(Duration.ofSeconds(7), call -> NEUTRAL);

		List<ReasonResultDto> results = service.generate(NAEJANG, List.of());

		assertThat(seqNos(results)).containsExactly(1, 2);
		capturedPrompts(2);
	}

	@Test
	@DisplayName("AC-RE-D3 응답마다 4초 → 경과 12초까지 호출, 16초에서 중단, seqNo [1..4], 호출 4회")
	void budgetStopsAfterFourSecondCalls() {
		respondByCall(Duration.ofSeconds(4), call -> NEUTRAL);

		List<ReasonResultDto> results = service.generate(NAEJANG, List.of());

		assertThat(seqNos(results)).containsExactly(1, 2, 3, 4);
		capturedPrompts(4);
	}

	@Test
	@DisplayName("AC-RE-D4 budget(): 기본(30초) 28초, callerTimeout 1초면 0(음수 아님)")
	void budgetIsCallerTimeoutMinusSafetyMargin() {
		assertThat(ReasonGenerationService.SAFETY_MARGIN).isEqualTo(Duration.ofSeconds(2));
		assertThat(service.budget()).isEqualTo(Duration.ofSeconds(28));
		assertThat(serviceWithTimeout(Duration.ofSeconds(1)).budget()).isEqualTo(Duration.ZERO);
		assertThat(serviceWithTimeout(Duration.ofSeconds(2)).budget()).isEqualTo(Duration.ZERO);
	}

	@Test
	@DisplayName("AC-RE-D4 예산 0(callerTimeout 1초)이어도 첫 슬롯은 시도 → 호출 1회, 결과 1개")
	void firstSlotAlwaysAttempted() {
		respond(NEUTRAL);

		List<ReasonResultDto> results = serviceWithTimeout(Duration.ofSeconds(1)).generate(NAEJANG, List.of());

		assertThat(seqNos(results)).containsExactly(1);
		capturedPrompts(1);
	}

	@Test
	@DisplayName("AC-RE-D5 예산 중단(2회 호출) + 두 응답 모두 폐기 → LLM_CALL_FAILED (끝까지 간 전부 폐기 C2 와 구분)")
	void budgetStopWithNoAcceptedThrows() {
		respondByCall(Duration.ofSeconds(7), call -> EMPTY_ARRAY);

		assertLlmCallFailed(catchThrowable(() -> service.generate(NAEJANG, List.of())));
		capturedPrompts(2);
	}

	@Test
	@DisplayName("AC-RE-D6 2번째 응답 전에 인터럽트 → 호출 2회, 결과 2개, 3번 호출 없음")
	void interruptStopsBeforeNextCall() {
		respondByCall(Duration.ZERO, call -> {
			if (call == 1) {
				Thread.currentThread().interrupt();
			}
			return NEUTRAL;
		});

		List<ReasonResultDto> results;
		try {
			results = service.generate(NAEJANG, List.of());
		}
		finally {
			Thread.interrupted();
		}

		assertThat(seqNos(results)).containsExactly(1, 2);
		capturedPrompts(2);
	}

	@Test
	@DisplayName("AC-RE-D6 1번째 응답에서 인터럽트 + 그 응답 폐기 → LLM_CALL_FAILED, 호출 1회")
	void interruptWithNoAcceptedThrows() {
		respondByCall(Duration.ZERO, call -> {
			Thread.currentThread().interrupt();
			return EMPTY_ARRAY;
		});

		Throwable thrown;
		try {
			thrown = catchThrowable(() -> service.generate(NAEJANG, List.of()));
		}
		finally {
			Thread.interrupted();
		}

		assertLlmCallFailed(thrown);
		capturedPrompts(1);
	}

	@Test
	@DisplayName("AC-RE-D7 complete 가 IllegalStateException → 변환 없이 그대로 전파, 호출 1회")
	void unexpectedRuntimeExceptionPropagates() {
		IllegalStateException failure = new IllegalStateException("contract violation");
		given(llmClient.complete(any(), any(), any())).willThrow(failure);

		assertThat(catchThrowable(() -> service.generate(NAEJANG, List.of()))).isSameAs(failure);
		capturedPrompts(1);
	}

	@Test
	@DisplayName("AC-RE-D7 complete 가 BusinessException(INVALID_REQUEST) → 잡지 않고 그대로 전파, 호출 1회")
	void otherErrorCodePropagates() {
		BusinessException failure = new BusinessException(ErrorCode.INVALID_REQUEST);
		given(llmClient.complete(any(), any(), any())).willThrow(failure);

		assertThat(catchThrowable(() -> service.generate(NAEJANG, List.of()))).isSameAs(failure);
		capturedPrompts(1);
	}

	// ================= L. 로그

	/** 서비스 로거를 DEBUG 로 낮춰 실행한다(다른 테스트가 Spring 로깅을 INFO 로 초기화했어도 DEBUG 를 받기 위함). */
	private static void withServiceDebug(Runnable body) {
		Logger logger = (Logger) LoggerFactory.getLogger(ReasonGenerationService.class);
		Level previous = logger.getLevel();
		logger.setLevel(Level.DEBUG);
		try {
			body.run();
		}
		finally {
			logger.setLevel(previous);
		}
	}

	private static List<ILoggingEvent> serviceEvents(LogCapture logs, Level level) {
		return logs.events().stream()
				.filter(event -> event.getLoggerName().equals(ReasonGenerationService.class.getName()))
				.filter(event -> event.getLevel() == level).toList();
	}

	@Test
	@DisplayName("AC-RE-L1 C1 시나리오: INFO 1줄(slots=5 generated=3 discarded=2 stop=NONE elapsedMs=), DEBUG 폐기 위치·규칙, 이름·문장·응답·프롬프트 없음")
	void logsCountsAndRulesOnly() {
		String[] bodies = {NEUTRAL, OK, ReasonFixtures.TRUNCATED_BODY, BLOCKED, NEUTRAL};
		respond(bodies);

		withServiceDebug(() -> {
			try (LogCapture logs = LogCapture.root()) {
				service.generate(NAEJANG, List.of());

				assertThat(serviceEvents(logs, Level.INFO)).singleElement()
						.satisfies(event -> assertThat(event.getFormattedMessage()).contains("reason.generate")
								.contains("slots=5").contains("generated=3").contains("discarded=2")
								.contains("stop=NONE").contains("elapsedMs="));
				assertThat(logs.messages()).anySatisfy(message -> assertThat(message)
						.contains("reason.discarded position=3 rule=MALFORMED"));
				assertThat(logs.messages()).anySatisfy(message -> assertThat(message)
						.contains("reason.discarded position=4 rule=BLOCKED_WORD"));

				List<String> forbidden = new ArrayList<>(List.of(bodies));
				NAEJANG.slots().forEach(slot -> forbidden.add(slot.placeName()));
				forbidden.add(ReasonFixtures.OK_REASON);
				forbidden.add(ReasonFixtures.NEUTRAL_REASON);
				forbidden.add(ReasonFixtures.BLOCKED_REASON);
				forbidden.add(ReasonPrompts.SYSTEM_PROMPT.lines().findFirst().orElseThrow());
				forbidden.add("일정 순서:");
				assertThat(logs.fullTexts()).allSatisfy(text -> forbidden
						.forEach(value -> assertThat(text).doesNotContain(value)));
			}
		});
	}

	@Test
	@DisplayName("AC-RE-L2 첫 호출 실패(메시지 'SECRET 국화회관') → 같은 인스턴스, INFO generated=0·stop=CALL_FAILED, 메시지·throwable 미기록")
	void failureLogOmitsExceptionMessage() {
		BusinessException failure = new BusinessException(ErrorCode.LLM_CALL_FAILED, "SECRET 국화회관");
		given(llmClient.complete(any(), any(), any())).willThrow(failure);

		withServiceDebug(() -> {
			try (LogCapture logs = LogCapture.root()) {
				assertThat(catchThrowable(() -> service.generate(NAEJANG, List.of()))).isSameAs(failure);

				assertThat(serviceEvents(logs, Level.INFO)).singleElement()
						.satisfies(event -> assertThat(event.getFormattedMessage()).contains("generated=0")
								.contains("stop=CALL_FAILED"));
				assertThat(logs.fullTexts()).allSatisfy(text -> assertThat(text).doesNotContain("SECRET")
						.doesNotContain("국화회관"));
				assertThat(logs.events()).allSatisfy(event -> assertThat(event.getThrowableProxy()).isNull());
			}
		});
	}
}
