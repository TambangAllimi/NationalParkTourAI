package com.npjourney.session.service;

import static com.npjourney.auth.support.BusinessAssertions.assertBusiness;
import static com.npjourney.session.support.ConditionFixtures.formCondition;
import static com.npjourney.session.support.ConditionFixtures.responseOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.same;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;

import com.npjourney.auth.support.BusinessAssertions;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.pipeline.port.ConditionExtraction;
import com.npjourney.session.dto.ConditionExtractRequestDto;
import com.npjourney.session.dto.ConditionExtractResponseDto;
import com.npjourney.session.dto.RefineInputResult;
import com.npjourney.session.dto.SessionConditionResponseDto;
import com.npjourney.session.policy.ConditionConflict;
import com.npjourney.session.policy.ConditionMergeResult;
import com.npjourney.session.policy.QuickAnswer;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.boot.test.system.CapturedOutput;
import org.springframework.boot.test.system.OutputCaptureExtension;
import org.springframework.transaction.support.TransactionSynchronizationManager;

@ExtendWith({MockitoExtension.class, OutputCaptureExtension.class})
@DisplayName("SessionRefineService 단위 테스트 (SessionConditionService·ConditionExtraction 은 Mockito mock)")
class SessionRefineServiceTest {

	private static final String SESSION_ID = "session-1";
	private static final String USER_TEXT = "사진 찍기 좋은 곳으로, 자주 쉬고 싶어요";

	@Mock
	SessionConditionService sessionConditionService;
	@Mock
	ConditionExtraction conditionExtraction;

	@InjectMocks
	SessionRefineService service;

	private final SessionConditionResponseDto tx1Response = responseOf("사진 위주", null);
	private final SessionConditionResponseDto tx2Response = responseOf("사진 위주", RestLevel.OFTEN);
	private final ExtractedConditionDto snapshot = new ExtractedConditionDto(ParkName.NAEJANGSAN, "부모님", null, null,
			null, "한식", "사진 위주", null);

	private static ConditionExtractRequestDto request(String userText, String... chips) {
		return new ConditionExtractRequestDto(SESSION_ID, userText, Arrays.asList(chips));
	}

	private RefineInputResult givenTx1(List<QuickAnswer> chips, String userText) {
		RefineInputResult tx1 = new RefineInputResult(tx1Response, snapshot);
		given(sessionConditionService.applyRefineInput(SESSION_ID, chips, userText)).willReturn(tx1);
		return tx1;
	}

	// ---- G5·G6·G7 칩 코드 파싱

	static Stream<Arguments> unknownChipLists() {
		return Stream.of(
				Arguments.of((Object) List.of("UNKNOWN")),
				Arguments.of((Object) List.of("PHOTO_FOCUS", "UNKNOWN")),
				Arguments.of((Object) Arrays.asList("PHOTO_FOCUS", null)),
				Arguments.of((Object) Arrays.asList((String) null)),
				Arguments.of((Object) List.of("")),
				Arguments.of((Object) List.of("   ")),
				Arguments.of((Object) List.of("photo_focus")),
				Arguments.of((Object) List.of("PHOTO_FOCUS ")),
				Arguments.of((Object) List.of(" PHOTO_FOCUS")));
	}

	@Nested
	@DisplayName("칩 코드 파싱 (AC-G5·G6·G7)")
	class ChipParsing {

		@ParameterizedTest(name = "[{index}] {0}")
		@MethodSource("com.npjourney.session.service.SessionRefineServiceTest#unknownChipLists")
		@DisplayName("AC-G5·G6 모르는 코드·null·빈·공백·대소문자 다른 원소가 하나라도 있으면 INVALID_REQUEST(기본 메시지)이고 아무것도 호출하지 않는다")
		void rejectsUnknownChipsWithoutAnyCall(List<String> chips) {
			ConditionExtractRequestDto request = new ConditionExtractRequestDto(SESSION_ID, USER_TEXT, chips);

			BusinessException thrown = BusinessAssertions.thrownBy(() -> service.extractAndSave(request));

			assertThat(thrown.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST);
			assertThat(thrown.getMessage()).isEqualTo(ErrorCode.INVALID_REQUEST.defaultMessage());
			verifyNoInteractions(sessionConditionService, conditionExtraction);
		}

		@Test
		@DisplayName("AC-G5 오류 메시지에 입력한 코드를 되풀이하지 않는다")
		void messageDoesNotEchoInput() {
			ConditionExtractRequestDto request = request(null, "SECRET_CODE_XYZ");

			BusinessException thrown = BusinessAssertions.thrownBy(() -> service.extractAndSave(request));

			assertThat(thrown.getMessage()).doesNotContain("SECRET_CODE_XYZ");
		}

		@Test
		@DisplayName("AC-G7 알려진 칩은 요청 순서·중복 그대로 QuickAnswer 목록이 되어 tx1 에 전달된다")
		void parsesKnownChipsKeepingOrderAndDuplicates() {
			List<QuickAnswer> expected = List.of(QuickAnswer.REST_OFTEN, QuickAnswer.PHOTO_FOCUS,
					QuickAnswer.PHOTO_FOCUS, QuickAnswer.SKIP_TODAY, QuickAnswer.LUNCH_KOREAN,
					QuickAnswer.QUIET_SCENERY);
			givenTx1(expected, null);

			service.extractAndSave(request(null, "REST_OFTEN", "PHOTO_FOCUS", "PHOTO_FOCUS", "SKIP_TODAY",
					"LUNCH_KOREAN", "QUIET_SCENERY"));

			verify(sessionConditionService).applyRefineInput(SESSION_ID, expected, null);
		}
	}

	// ---- D1 · D5 userText 없음

	@Nested
	@DisplayName("userText 없음 → ConditionExtraction 호출 0회 (AC-D1·D5)")
	class WithoutUserText {

		@ParameterizedTest(name = "[{index}] userText=\"{0}\"")
		@NullAndEmptySource
		@ValueSource(strings = {"   ", "\n\t", " "})
		@DisplayName("AC-D1·D5 칩이 있어도 null·빈·공백 userText 면 extract 를 호출하지 않고 tx1 응답 + extractionFailed=false 로 끝낸다")
		void doesNotCallExtractionWithChips(String blank) {
			RefineInputResult tx1 = givenTx1(List.of(QuickAnswer.PHOTO_FOCUS), blank);

			ConditionExtractResponseDto result = service.extractAndSave(request(blank, "PHOTO_FOCUS"));

			assertThat(result).isEqualTo(new ConditionExtractResponseDto(tx1.response(), false));
			verifyNoInteractions(conditionExtraction);
			verify(sessionConditionService, times(1)).applyRefineInput(SESSION_ID, List.of(QuickAnswer.PHOTO_FOCUS),
					blank);
			verify(sessionConditionService, never()).applyExtractionResult(any(), any());
			verifyNoMoreInteractions(sessionConditionService);
		}

		@ParameterizedTest(name = "[{index}] userText=\"{0}\"")
		@NullAndEmptySource
		@ValueSource(strings = {"   ", "\n\t"})
		@DisplayName("AC-D1 칩이 없어도(빈 목록) null·빈·공백 userText 면 extract 를 호출하지 않는다")
		void doesNotCallExtractionWithoutChips(String blank) {
			givenTx1(List.of(), blank);

			ConditionExtractResponseDto result = service.extractAndSave(request(blank));

			assertThat(result.extractionFailed()).isFalse();
			assertThat(result.condition()).isEqualTo(tx1Response);
			verifyNoInteractions(conditionExtraction);
			verify(sessionConditionService, never()).applyExtractionResult(any(), any());
		}

		@Test
		@DisplayName("AC-D5 userText 가 없으면 applyRefineInput 만 호출한다")
		void onlyTx1IsCalled() {
			givenTx1(List.of(), null);

			service.extractAndSave(request(null));

			verify(sessionConditionService, times(1)).applyRefineInput(SESSION_ID, List.of(), null);
			verifyNoMoreInteractions(sessionConditionService);
			verifyNoInteractions(conditionExtraction);
		}
	}

	// ---- D2·D5·D6 userText 있음

	@Nested
	@DisplayName("userText 있음 → extract 정확히 1회 (AC-D2·D5·D6)")
	class WithUserText {

		@Test
		@DisplayName("AC-D2 userText 원문(strip 안 함)과 tx1 스냅샷으로 extract 를 정확히 1회 호출하고 interpretReplan 은 부르지 않는다")
		void callsExtractExactlyOnceWithRawTextAndSnapshot() {
			String rawText = "  " + USER_TEXT + " \n";
			RefineInputResult tx1 = givenTx1(List.of(QuickAnswer.PHOTO_FOCUS), rawText);
			given(conditionExtraction.extract(eq(rawText), same(tx1.currentCondition())))
					.willReturn(ExtractedConditionDto.empty());
			given(sessionConditionService.applyExtractionResult(eq(SESSION_ID), any(ConditionMergeResult.class)))
					.willReturn(tx2Response);

			service.extractAndSave(request(rawText, "PHOTO_FOCUS"));

			verify(conditionExtraction, times(1)).extract(eq(rawText), same(tx1.currentCondition()));
			verify(conditionExtraction, never()).interpretReplan(any());
			verifyNoMoreInteractions(conditionExtraction);
		}

		@Test
		@DisplayName("AC-D5 applyRefineInput → extract → applyExtractionResult 를 이 순서로 각 1회 호출한다")
		void callsInOrder() {
			RefineInputResult tx1 = givenTx1(List.of(QuickAnswer.PHOTO_FOCUS), USER_TEXT);
			given(conditionExtraction.extract(USER_TEXT, tx1.currentCondition()))
					.willReturn(ExtractedConditionDto.empty());
			given(sessionConditionService.applyExtractionResult(eq(SESSION_ID), any(ConditionMergeResult.class)))
					.willReturn(tx2Response);

			service.extractAndSave(request(USER_TEXT, "PHOTO_FOCUS"));

			InOrder order = inOrder(sessionConditionService, conditionExtraction);
			order.verify(sessionConditionService, times(1)).applyRefineInput(eq(SESSION_ID), any(), eq(USER_TEXT));
			order.verify(conditionExtraction, times(1)).extract(eq(USER_TEXT), any());
			order.verify(sessionConditionService, times(1)).applyExtractionResult(eq(SESSION_ID),
					any(ConditionMergeResult.class));
			order.verifyNoMoreInteractions();
		}

		@Test
		@DisplayName("AC-D5·H1 extract 는 트랜잭션이 활성이 아닌 상태에서 호출된다(통합 테스트가 실제 트랜잭션으로 재확인)")
		void extractRunsOutsideTransaction() {
			AtomicBoolean actualTransactionActive = new AtomicBoolean(true);
			AtomicBoolean synchronizationActive = new AtomicBoolean(true);
			RefineInputResult tx1 = givenTx1(List.of(), USER_TEXT);
			given(conditionExtraction.extract(USER_TEXT, tx1.currentCondition())).willAnswer(invocation -> {
				actualTransactionActive.set(TransactionSynchronizationManager.isActualTransactionActive());
				synchronizationActive.set(TransactionSynchronizationManager.isSynchronizationActive());
				return ExtractedConditionDto.empty();
			});
			given(sessionConditionService.applyExtractionResult(eq(SESSION_ID), any())).willReturn(tx2Response);

			service.extractAndSave(request(USER_TEXT));

			assertThat(actualTransactionActive).isFalse();
			assertThat(synchronizationActive).isFalse();
		}

		@Test
		@DisplayName("성공하면 병합 결과로 applyExtractionResult 를 호출하고 그 응답 + extractionFailed=false 를 돌려준다")
		void mergesAndReturnsTx2Response() {
			ExtractedConditionDto extracted = new ExtractedConditionDto(ParkName.DEOGYUSAN, "친구", null, null, null,
					"한식", "사진 위주", RestLevel.OFTEN);
			RefineInputResult tx1 = givenTx1(List.of(QuickAnswer.PHOTO_FOCUS), USER_TEXT);
			given(conditionExtraction.extract(USER_TEXT, tx1.currentCondition())).willReturn(extracted);
			given(sessionConditionService.applyExtractionResult(eq(SESSION_ID), any(ConditionMergeResult.class)))
					.willReturn(tx2Response);

			ConditionExtractResponseDto result = service.extractAndSave(request(USER_TEXT, "PHOTO_FOCUS"));

			ArgumentCaptor<ConditionMergeResult> merge = ArgumentCaptor.forClass(ConditionMergeResult.class);
			verify(sessionConditionService).applyExtractionResult(eq(SESSION_ID), merge.capture());
			// snapshot: region=NAEJANGSAN, companion=부모님, foodPref=한식, travelStyle=사진 위주 → region·companion 충돌, restLevel 채움
			assertThat(merge.getValue().applied())
					.isEqualTo(new ExtractedConditionDto(null, null, null, null, null, null, null, RestLevel.OFTEN));
			assertThat(merge.getValue().conflicts()).containsExactly(
					new ConditionConflict("region", "NAEJANGSAN", "DEOGYUSAN"),
					new ConditionConflict("companion", "부모님", "친구"));
			assertThat(result).isEqualTo(new ConditionExtractResponseDto(tx2Response, false));
		}

		@Test
		@DisplayName("AC-D6 extract 가 empty() 를 돌려줘도 tx2 를 호출하고(빈 병합 결과) 성공 응답이다")
		void emptyExtractionStillCallsTx2() {
			RefineInputResult tx1 = givenTx1(List.of(), USER_TEXT);
			given(conditionExtraction.extract(USER_TEXT, tx1.currentCondition()))
					.willReturn(ExtractedConditionDto.empty());
			given(sessionConditionService.applyExtractionResult(eq(SESSION_ID), any(ConditionMergeResult.class)))
					.willReturn(tx2Response);

			ConditionExtractResponseDto result = service.extractAndSave(request(USER_TEXT));

			ArgumentCaptor<ConditionMergeResult> merge = ArgumentCaptor.forClass(ConditionMergeResult.class);
			verify(sessionConditionService).applyExtractionResult(eq(SESSION_ID), merge.capture());
			assertThat(merge.getValue()).isEqualTo(new ConditionMergeResult(ExtractedConditionDto.empty(), List.of()));
			assertThat(result.extractionFailed()).isFalse();
		}
	}

	// ---- E LLM 실패

	static Stream<Arguments> failures() {
		return Stream.of(
				Arguments.of("BusinessException(LLM_CALL_FAILED)", new BusinessException(ErrorCode.LLM_CALL_FAILED)),
				Arguments.of("IllegalStateException", new IllegalStateException("boom: raw LLM response")),
				Arguments.of("타임아웃성 RuntimeException", new RuntimeException("read timed out")),
				Arguments.of("null 반환", null));
	}

	private void givenExtractionFails(RefineInputResult tx1, Throwable failure) {
		if (failure == null) {
			given(conditionExtraction.extract(USER_TEXT, tx1.currentCondition())).willReturn(null);
		}
		else {
			given(conditionExtraction.extract(USER_TEXT, tx1.currentCondition())).willThrow((RuntimeException) failure);
		}
	}

	@Nested
	@DisplayName("LLM 실패 (AC-E1~E3·E6)")
	class ExtractionFailure {

		@ParameterizedTest(name = "[{index}] {0}")
		@MethodSource("com.npjourney.session.service.SessionRefineServiceTest#failures")
		@DisplayName("AC-E1~E3·E6 예외·null 이면 예외를 삼키고 tx1 응답 + extractionFailed=true 를 돌려주며 tx2 는 호출하지 않는다")
		void returnsTx1ResponseWithExtractionFailed(String description, Throwable failure) {
			RefineInputResult tx1 = givenTx1(List.of(QuickAnswer.PHOTO_FOCUS), USER_TEXT);
			givenExtractionFails(tx1, failure);

			ConditionExtractResponseDto result = service.extractAndSave(request(USER_TEXT, "PHOTO_FOCUS"));

			assertThat(result).isEqualTo(new ConditionExtractResponseDto(tx1Response, true));
			assertThat(result.extractionFailed()).isTrue();
			verify(sessionConditionService, never()).applyExtractionResult(any(), any());
			verify(sessionConditionService, times(1)).applyRefineInput(eq(SESSION_ID), any(), eq(USER_TEXT));
		}

		@ParameterizedTest(name = "[{index}] {0}")
		@MethodSource("com.npjourney.session.service.SessionRefineServiceTest#failures")
		@DisplayName("AC-E1~E3 실패 때도 extract 는 정확히 1회만 호출한다(재시도 없음)")
		void doesNotRetry(String description, Throwable failure) {
			RefineInputResult tx1 = givenTx1(List.of(), USER_TEXT);
			givenExtractionFails(tx1, failure);

			service.extractAndSave(request(USER_TEXT));

			verify(conditionExtraction, times(1)).extract(any(), any());
		}

		@Test
		@DisplayName("AC-E6 로그에는 sessionId 와 예외 클래스 이름만 있고 userText·예외 메시지는 없다")
		void logsOnlySessionIdAndExceptionClass(CapturedOutput output) {
			String secretMessage = "RAW-LLM-RESPONSE-SECRET-12345";
			String secretText = "비밀스러운 개인 상황 텍스트 ZZZ";
			RefineInputResult tx1 = new RefineInputResult(tx1Response, snapshot);
			given(sessionConditionService.applyRefineInput(SESSION_ID, List.of(), secretText)).willReturn(tx1);
			given(conditionExtraction.extract(secretText, tx1.currentCondition()))
					.willThrow(new IllegalStateException(secretMessage));

			service.extractAndSave(request(secretText));

			assertThat(output.getAll()).contains(SESSION_ID).contains("IllegalStateException")
					.doesNotContain(secretMessage).doesNotContain(secretText);
		}

		@Test
		@DisplayName("AC-E6 BusinessException(LLM_CALL_FAILED) 도 클래스 이름만 로그에 남기고 메시지·userText 는 남기지 않는다")
		void logsOnlyClassNameForBusinessException(CapturedOutput output) {
			String secretText = "비밀스러운 개인 상황 텍스트 QQQ";
			RefineInputResult tx1 = new RefineInputResult(tx1Response, snapshot);
			given(sessionConditionService.applyRefineInput(SESSION_ID, List.of(), secretText)).willReturn(tx1);
			given(conditionExtraction.extract(secretText, tx1.currentCondition()))
					.willThrow(new BusinessException(ErrorCode.LLM_CALL_FAILED, "LLM-SECRET-DETAIL"));

			service.extractAndSave(request(secretText));

			assertThat(output.getAll()).contains(SESSION_ID).contains("BusinessException")
					.doesNotContain("LLM-SECRET-DETAIL").doesNotContain(secretText);
		}
	}

	// ---- H5 tx2 예외 전파, 404/403 전파

	@Nested
	@DisplayName("예외 전파 (AC-H5·G2·G3)")
	class Propagation {

		@Test
		@DisplayName("AC-H5 tx2 가 RuntimeException 을 던지면 그대로 전파하고(extractionFailed 로 바꾸지 않음) tx1 은 이미 1회 호출돼 있다")
		void propagatesTx2Failure() {
			RuntimeException dbFailure = new RuntimeException("db down");
			RefineInputResult tx1 = givenTx1(List.of(QuickAnswer.PHOTO_FOCUS), USER_TEXT);
			given(conditionExtraction.extract(USER_TEXT, tx1.currentCondition()))
					.willReturn(ExtractedConditionDto.empty());
			given(sessionConditionService.applyExtractionResult(eq(SESSION_ID), any(ConditionMergeResult.class)))
					.willThrow(dbFailure);

			assertThatThrownBy(() -> service.extractAndSave(request(USER_TEXT, "PHOTO_FOCUS"))).isSameAs(dbFailure);

			verify(sessionConditionService, times(1)).applyRefineInput(eq(SESSION_ID), any(), eq(USER_TEXT));
		}

		@Test
		@DisplayName("AC-G3 tx1 의 SESSION_NOT_FOUND 는 그대로 전파되고 extract 를 호출하지 않는다")
		void propagatesSessionNotFound() {
			given(sessionConditionService.applyRefineInput(SESSION_ID, List.of(), USER_TEXT))
					.willThrow(new BusinessException(ErrorCode.SESSION_NOT_FOUND));

			assertBusiness(() -> service.extractAndSave(request(USER_TEXT)), ErrorCode.SESSION_NOT_FOUND);

			verifyNoInteractions(conditionExtraction);
			verify(sessionConditionService, never()).applyExtractionResult(any(), any());
		}

		@Test
		@DisplayName("AC-G2 tx1 의 FORBIDDEN 은 그대로 전파되고 extract 를 호출하지 않는다")
		void propagatesForbidden() {
			given(sessionConditionService.applyRefineInput(SESSION_ID, List.of(QuickAnswer.PHOTO_FOCUS), USER_TEXT))
					.willThrow(new BusinessException(ErrorCode.FORBIDDEN));

			assertBusiness(() -> service.extractAndSave(request(USER_TEXT, "PHOTO_FOCUS")), ErrorCode.FORBIDDEN);

			verifyNoInteractions(conditionExtraction);
			verify(sessionConditionService, never()).applyExtractionResult(any(), any());
		}

		@Test
		@DisplayName("요청 객체의 quickAnswers 목록을 호출 중에 바꾸지 않는다")
		void doesNotMutateRequest() {
			ConditionExtractRequestDto request = request(null, "PHOTO_FOCUS", "REST_OFTEN");
			List<String> before = new ArrayList<>(request.quickAnswers());
			givenTx1(List.of(QuickAnswer.PHOTO_FOCUS, QuickAnswer.REST_OFTEN), null);

			service.extractAndSave(request);

			assertThat(request.quickAnswers()).isEqualTo(before);
		}
	}
}
