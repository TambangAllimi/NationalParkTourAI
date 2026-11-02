package com.npjourney.record.service;

import static com.npjourney.record.service.StoryEntityFixtures.JOURNEY_ID;
import static com.npjourney.record.support.StoryFixtures.DIARY;
import static com.npjourney.record.support.StoryFixtures.MEMO_LEAVES;
import static com.npjourney.record.support.StoryFixtures.NAEJANG_LOG;
import static com.npjourney.record.support.StoryFixtures.OK_STORY;
import static com.npjourney.record.support.StoryFixtures.TRIP_MEMO;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowable;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.orchestration.LogCapture;
import com.npjourney.record.dto.TravelStoryResponseDto;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/** STY-01 흐름 tx1 → Step F → tx2(AC-ST-F11 뒤 절반, AC-ST-L3). 두 협력자는 mock. */
@ExtendWith(MockitoExtension.class)
@DisplayName("TravelStoryCreateService 흐름·로그 (단위)")
class TravelStoryCreateServiceTest {

	private static final TravelStoryResponseDto CREATED = new TravelStoryResponseDto(3001L, JOURNEY_ID, OK_STORY, null,
			null, null, null, null);

	@Mock
	private TravelStoryService storyService;
	@Mock
	private StoryGeneration storyGeneration;

	private TravelStoryCreateService service() {
		return new TravelStoryCreateService(storyService, storyGeneration);
	}

	private static List<ILoggingEvent> createEvents(LogCapture logs) {
		return logs.events().stream()
				.filter(event -> event.getLoggerName().equals(TravelStoryCreateService.class.getName()))
				.filter(event -> event.getFormattedMessage().contains("story.create")).toList();
	}

	private static void assertNoRecordText(LogCapture logs) {
		assertThat(logs.fullTexts()).allSatisfy(text -> assertThat(text).doesNotContain(OK_STORY)
				.doesNotContain(DIARY).doesNotContain(TRIP_MEMO).doesNotContain(MEMO_LEAVES));
	}

	@Test
	@DisplayName("AC-ST-F11 tx1 → generate → tx2 순서로 각각 1회, tx2 결과를 그대로 돌려준다")
	void runsThreeStepsInOrder() {
		given(storyService.prepareGeneration(JOURNEY_ID)).willReturn(NAEJANG_LOG);
		given(storyGeneration.generate(NAEJANG_LOG)).willReturn(OK_STORY);
		given(storyService.saveGenerated(JOURNEY_ID, OK_STORY)).willReturn(CREATED);

		TravelStoryResponseDto result = service().create(JOURNEY_ID);

		assertThat(result).isSameAs(CREATED);
		InOrder order = inOrder(storyService, storyGeneration);
		order.verify(storyService).prepareGeneration(JOURNEY_ID);
		order.verify(storyGeneration).generate(NAEJANG_LOG);
		order.verify(storyService).saveGenerated(JOURNEY_ID, OK_STORY);
		order.verifyNoMoreInteractions();
	}

	@Test
	@DisplayName("AC-ST-F11 generate 가 LLM_CALL_FAILED 면 같은 예외를 전파하고 saveGenerated 를 부르지 않는다")
	void generationFailureSkipsSave() {
		BusinessException failure = new BusinessException(ErrorCode.LLM_CALL_FAILED);
		given(storyService.prepareGeneration(JOURNEY_ID)).willReturn(NAEJANG_LOG);
		given(storyGeneration.generate(NAEJANG_LOG)).willThrow(failure);

		Throwable thrown = catchThrowable(() -> service().create(JOURNEY_ID));

		assertThat(thrown).isSameAs(failure);
		verify(storyService, never()).saveGenerated(any(), any());
	}

	@Test
	@DisplayName("AC-ST-F11 tx1 이 409 면 generate·saveGenerated 를 부르지 않는다")
	void preparationFailureSkipsGeneration() {
		BusinessException duplicate = new BusinessException(ErrorCode.DUPLICATE_STORY);
		given(storyService.prepareGeneration(JOURNEY_ID)).willThrow(duplicate);

		Throwable thrown = catchThrowable(() -> service().create(JOURNEY_ID));

		assertThat(thrown).isSameAs(duplicate);
		verifyNoInteractions(storyGeneration);
		verify(storyService, times(1)).prepareGeneration(JOURNEY_ID);
		verify(storyService, never()).saveGenerated(any(), any());
	}

	// ---- L3

	@Test
	@DisplayName("AC-ST-L3 성공 → INFO 1줄 story.create journeyId=<uuid> outcome=CREATED elapsedMs=, 본문·일기 문장 없음")
	void logsCreated() {
		given(storyService.prepareGeneration(JOURNEY_ID)).willReturn(NAEJANG_LOG);
		given(storyGeneration.generate(NAEJANG_LOG)).willReturn(OK_STORY);
		given(storyService.saveGenerated(JOURNEY_ID, OK_STORY)).willReturn(CREATED);

		try (LogCapture logs = LogCapture.root()) {
			service().create(JOURNEY_ID);

			assertThat(createEvents(logs)).singleElement().satisfies(event -> {
				assertThat(event.getLevel()).isEqualTo(Level.INFO);
				assertThat(event.getFormattedMessage()).contains("story.create journeyId=" + JOURNEY_ID)
						.contains("outcome=CREATED").contains("elapsedMs=");
			});
			assertNoRecordText(logs);
		}
	}

	@Test
	@DisplayName("AC-ST-L3 생성 실패 → INFO outcome=LLM_FAILED, 예외 메시지·본문·일기 없음")
	void logsLlmFailure() {
		given(storyService.prepareGeneration(JOURNEY_ID)).willReturn(NAEJANG_LOG);
		given(storyGeneration.generate(NAEJANG_LOG)).willThrow(new BusinessException(ErrorCode.LLM_CALL_FAILED));

		try (LogCapture logs = LogCapture.root()) {
			catchThrowable(() -> service().create(JOURNEY_ID));

			assertThat(createEvents(logs)).singleElement().satisfies(event -> {
				assertThat(event.getLevel()).isEqualTo(Level.INFO);
				assertThat(event.getFormattedMessage()).contains("journeyId=" + JOURNEY_ID).contains("outcome=LLM_FAILED");
			});
			assertNoRecordText(logs);
		}
	}

	@ParameterizedTest(name = "AC-ST-L3 tx2 가 {0} → 같은 예외 전파, INFO outcome={1}")
	@CsvSource({"DUPLICATE_STORY, DUPLICATE_AFTER_GENERATION", "JOURNEY_NOT_FOUND, JOURNEY_GONE"})
	void logsSaveFailure(ErrorCode code, String outcome) {
		BusinessException failure = new BusinessException(code);
		given(storyService.prepareGeneration(JOURNEY_ID)).willReturn(NAEJANG_LOG);
		given(storyGeneration.generate(NAEJANG_LOG)).willReturn(OK_STORY);
		given(storyService.saveGenerated(JOURNEY_ID, OK_STORY)).willThrow(failure);

		try (LogCapture logs = LogCapture.root()) {
			Throwable thrown = catchThrowable(() -> service().create(JOURNEY_ID));

			assertThat(thrown).isSameAs(failure);
			assertThat(createEvents(logs)).singleElement()
					.satisfies(event -> assertThat(event.getFormattedMessage()).contains("outcome=" + outcome));
			assertNoRecordText(logs);
		}
	}

	@Test
	@DisplayName("AC-ST-L3 tx1 단계 409 → story.create 로그 없음")
	void noLogBeforeGeneration() {
		BusinessException duplicate = new BusinessException(ErrorCode.DUPLICATE_STORY);
		given(storyService.prepareGeneration(JOURNEY_ID)).willThrow(duplicate);

		try (LogCapture logs = LogCapture.root()) {
			assertThat(catchThrowable(() -> service().create(JOURNEY_ID))).isSameAs(duplicate);

			assertThat(createEvents(logs)).isEmpty();
			assertThat(logs.messages()).noneMatch(message -> message.contains("story.create"));
		}
	}
}
