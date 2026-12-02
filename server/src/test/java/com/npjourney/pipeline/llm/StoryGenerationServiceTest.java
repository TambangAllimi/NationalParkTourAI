package com.npjourney.pipeline.llm;

import static com.npjourney.record.support.StoryFixtures.*;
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
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.orchestration.LogCapture;
import com.npjourney.record.dto.VisitLogDto;
import java.util.ArrayList;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.slf4j.LoggerFactory;

/** Step F 서비스(AC-ST-D1~D5, L1·L2). LlmClient 는 mock, 기대 프롬프트는 Handoff 2.8 원문. Spring 없음. */
@ExtendWith(MockitoExtension.class)
@DisplayName("StoryGenerationService 1회 호출·거절·로그 (단위)")
class StoryGenerationServiceTest {

	private static final String ENGLISH_STORY = "Today we walked along the autumn trail and visited the market.";

	@Mock
	private LlmClient llmClient;

	private StoryGenerationService service() {
		return new StoryGenerationService(llmClient);
	}

	private void respond(String body) {
		given(llmClient.complete(any(), any(), any())).willReturn(body);
	}

	private void verifySingleStoryCall() {
		verify(llmClient, times(1)).complete(eq(LlmStep.STORY_GENERATION), eq(StoryPrompts.SYSTEM_PROMPT),
				eq(NAEJANG_USER_PROMPT));
	}

	private static void assertLlmCallFailed(Throwable thrown) {
		assertThat(thrown).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.LLM_CALL_FAILED));
	}

	// ---- D1

	@Test
	@DisplayName("AC-ST-D1 NAEJANG_LOG + 응답 storyBody(OK_STORY) → OK_STORY, complete(STORY_GENERATION, SYSTEM_PROMPT, userPrompt) 정확히 1회")
	void generatesStory() {
		respond(storyBody(OK_STORY));

		String story = service().generate(NAEJANG_LOG);

		assertThat(story).isEqualTo(OK_STORY);
		verifySingleStoryCall();
	}

	@Test
	@DisplayName("AC-ST-D1 본문에 옮겨 적힌 입력 표시 '(식당·카페)' 는 지우고 돌려준다")
	void removesFoodPlaceMarkCopiedIntoStory() {
		respond(storyBody("점심은 국화회관(식당·카페)에서 먹었다.\n\n오후에는 녹원전통찻집(식당·카페)에 들렀다."));

		String story = service().generate(NAEJANG_LOG);

		assertThat(story).isEqualTo("점심은 국화회관에서 먹었다.\n\n오후에는 녹원전통찻집에 들렀다.");
	}

	// ---- D2

	@Test
	@DisplayName("AC-ST-D2 complete 가 BusinessException(LLM_CALL_FAILED) → 같은 인스턴스 전파, 호출 1회")
	void propagatesCallFailure() {
		BusinessException failure = new BusinessException(ErrorCode.LLM_CALL_FAILED);
		given(llmClient.complete(any(), any(), any())).willThrow(failure);

		assertThat(catchThrowable(() -> service().generate(NAEJANG_LOG))).isSameAs(failure);
		verifySingleStoryCall();
	}

	// ---- D3

	static Stream<String> rejectedBodies() {
		return Stream.of("[]", "{\"story\":\"\"}", storyBody(ENGLISH_STORY), storyBody("가".repeat(2001)));
	}

	@ParameterizedTest(name = "AC-ST-D3 [{index}] 거절 응답 → LLM_CALL_FAILED, 호출 정확히 1회(재시도 없음)")
	@MethodSource("rejectedBodies")
	void rejectsWithoutRetry(String body) {
		respond(body);

		assertLlmCallFailed(catchThrowable(() -> service().generate(NAEJANG_LOG)));
		verifySingleStoryCall();
	}

	// ---- D4

	@Test
	@DisplayName("AC-ST-D4 complete 가 IllegalStateException(계약 밖) → 그대로 전파, 호출 1회")
	void propagatesUnexpectedException() {
		IllegalStateException unexpected = new IllegalStateException("계약 밖");
		given(llmClient.complete(any(), any(), any())).willThrow(unexpected);

		assertThat(catchThrowable(() -> service().generate(NAEJANG_LOG))).isSameAs(unexpected);
		verifySingleStoryCall();
	}

	// ---- D5

	@Test
	@DisplayName("AC-ST-D5 generate(null) → NullPointerException, LLM 호출 없음")
	void nullInput() {
		assertThatThrownBy(() -> service().generate(null)).isInstanceOf(NullPointerException.class);
		verifyNoInteractions(llmClient);
	}

	@Test
	@DisplayName("AC-ST-D5 빈 VisitLogDto → IllegalArgumentException, LLM 호출 없음")
	void emptyInput() {
		assertThatThrownBy(() -> service().generate(new VisitLogDto(List.of(), null, null)))
				.isInstanceOf(IllegalArgumentException.class);
		verifyNoInteractions(llmClient);
	}

	// ---- L

	/** 서비스 로거를 DEBUG 로 낮춰 실행한다(DEBUG 로그에도 민감값이 없어야 한다). */
	private static void withServiceDebug(Runnable body) {
		Logger logger = (Logger) LoggerFactory.getLogger(StoryGenerationService.class);
		Level previous = logger.getLevel();
		logger.setLevel(Level.DEBUG);
		try {
			body.run();
		}
		finally {
			logger.setLevel(previous);
		}
	}

	private static List<ILoggingEvent> serviceInfoEvents(LogCapture logs) {
		return logs.events().stream()
				.filter(event -> event.getLoggerName().equals(StoryGenerationService.class.getName()))
				.filter(event -> event.getLevel() == Level.INFO).toList();
	}

	private static List<String> sensitiveTexts() {
		List<String> values = new ArrayList<>(List.of(TRAIL, RESTAURANT, TEA_HOUSE, MARKET, MEMO_LEAVES, MEMO_PARENTS,
				MEMO_BIBIMBAP, TRIP_MEMO, DIARY, OK_STORY, "[방문한 장소]"));
		values.add(StoryPrompts.SYSTEM_PROMPT.lines().findFirst().orElseThrow());
		return values;
	}

	@Test
	@DisplayName("AC-ST-L1 D1 → INFO 정확히 1줄(story.generate places=4 outcome=OK rule=- chars= elapsedMs=), 장소·메모·일기·본문·프롬프트 없음")
	void logsCountsOnly() {
		respond(storyBody(OK_STORY));

		withServiceDebug(() -> {
			try (LogCapture logs = LogCapture.root()) {
				service().generate(NAEJANG_LOG);

				assertThat(serviceInfoEvents(logs)).singleElement()
						.satisfies(event -> assertThat(event.getFormattedMessage()).contains("story.generate")
								.contains("places=4").contains("outcome=OK").contains("rule=-")
								.contains("chars=" + OK_STORY.codePointCount(0, OK_STORY.length()))
								.contains("elapsedMs="));
				assertThat(logs.fullTexts()).allSatisfy(text -> sensitiveTexts()
						.forEach(value -> assertThat(text).doesNotContain(value)));
			}
		});
	}

	@Test
	@DisplayName("AC-ST-L2 영어 응답 → INFO outcome=REJECTED rule=NOT_KOREAN chars=0, 응답 본문 없음")
	void logsRejection() {
		respond(storyBody(ENGLISH_STORY));

		withServiceDebug(() -> {
			try (LogCapture logs = LogCapture.root()) {
				catchThrowable(() -> service().generate(NAEJANG_LOG));

				assertThat(serviceInfoEvents(logs)).singleElement()
						.satisfies(event -> assertThat(event.getFormattedMessage()).contains("outcome=REJECTED")
								.contains("rule=NOT_KOREAN").contains("chars=0"));
				assertThat(logs.fullTexts()).allSatisfy(text -> assertThat(text).doesNotContain("Today we walked")
						.doesNotContain(DIARY));
			}
		});
	}

	@Test
	@DisplayName("AC-ST-L2 호출 실패(메시지 'SECRET 일기') → 같은 인스턴스 전파, INFO outcome=CALL_FAILED, SECRET·일기 없음, throwable 미첨부")
	void logsCallFailureWithoutMessage() {
		BusinessException failure = new BusinessException(ErrorCode.LLM_CALL_FAILED, "SECRET 일기");
		given(llmClient.complete(any(), any(), any())).willThrow(failure);

		withServiceDebug(() -> {
			try (LogCapture logs = LogCapture.root()) {
				assertThat(catchThrowable(() -> service().generate(NAEJANG_LOG))).isSameAs(failure);

				assertThat(serviceInfoEvents(logs)).singleElement()
						.satisfies(event -> assertThat(event.getFormattedMessage()).contains("outcome=CALL_FAILED"));
				assertThat(logs.fullTexts()).allSatisfy(text -> assertThat(text).doesNotContain("SECRET")
						.doesNotContain("일기"));
				assertThat(logs.events()).allSatisfy(event -> assertThat(event.getThrowableProxy()).isNull());
			}
		});
	}
}
