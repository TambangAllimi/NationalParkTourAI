package com.npjourney.journey.replan;

import static com.npjourney.journey.integration.EditFixtures.JOURNEY_ID;
import static com.npjourney.journey.integration.EditFixtures.OWNER_ID;
import static com.npjourney.journey.integration.EditFixtures.SESSION_ID;
import static com.npjourney.journey.replan.ReplanFixtures.MSG_BEFORE_FROZEN;
import static com.npjourney.journey.replan.ReplanFixtures.MSG_NOT_UNDERSTOOD;
import static com.npjourney.journey.replan.ReplanFixtures.MSG_NO_REASON;
import static com.npjourney.journey.replan.ReplanFixtures.MSG_OTHER_DATE;
import static com.npjourney.journey.replan.ReplanFixtures.MSG_UNAVAILABLE;
import static com.npjourney.journey.replan.ReplanFixtures.TEXT_ADD_REST;
import static com.npjourney.journey.replan.ReplanFixtures.TEXT_REDUCE_WALK;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.EditType;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUser;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.dto.EditCommit;
import com.npjourney.journey.dto.EditCommitItem;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.ReplanConfirmRequestDto;
import com.npjourney.journey.dto.ReplanProposalResponseDto;
import com.npjourney.journey.dto.ReplanRequestDto;
import com.npjourney.journey.integration.EditFixtures;
import com.npjourney.journey.integration.EditFixtures.EditScenario;
import com.npjourney.journey.replan.ReplanPortStubs.Sequence;
import com.npjourney.journey.replan.ReplanPortStubs.StubCandidateSearch;
import com.npjourney.journey.replan.ReplanPortStubs.StubTravelTimeService;
import com.npjourney.journey.service.JourneyEditService;
import com.npjourney.pipeline.orchestration.LogCapture;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.session.service.SessionConditionService;
import com.npjourney.user.dto.UserProfileResponseDto;
import com.npjourney.user.service.UserProfileService;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;

/**
 * ReplanOrchestrator 흐름(AC-RP-V8·F7·F8·P2·P3·P5·P8·P9·K5·A5·W8). 서비스·세션·프로필은 Mockito mock, 포트는 스크립트 가능한
 * 스텁, ReplanPlanner 는 실제(대부분)다. 트랜잭션 경계(commit 의 한 트랜잭션·잠금)는 2차 통합 테스트가 본다.
 */
@DisplayName("ReplanOrchestrator (Spring 없음: 서비스 mock + 포트 스텁 + 실제 ReplanPlanner)")
class ReplanOrchestratorTest {

	private static final String TIME_11_10 = "2026-10-17T11:10:00+09:00";
	private static final double LAT = 35.5;
	private static final double LNG = 126.885;
	private static final String SECRET_TEXT = "발이 너무 아파서 못 걷겠어요 비밀문장";

	private JourneyEditService editService;
	private SessionConditionService sessionService;
	private UserProfileService profileService;
	private CurrentUserProvider currentUser;
	private ScriptableConditionExtraction extraction;
	private StubCandidateSearch search;
	private StubTravelTimeService travel;
	private Sequence sequence;
	private ReplanOrchestrator orchestrator;
	private EditScenario scenario;
	private SessionCondition session;

	@BeforeEach
	void setUp() {
		sequence = new Sequence();
		editService = mock(JourneyEditService.class);
		sessionService = mock(SessionConditionService.class);
		profileService = mock(UserProfileService.class);
		currentUser = mock(CurrentUserProvider.class);
		extraction = new ScriptableConditionExtraction().recordInto(sequence);
		search = new StubCandidateSearch().recordInto(sequence);
		travel = new StubTravelTimeService().recordInto(sequence);
		orchestrator = new ReplanOrchestrator(editService, sessionService, profileService, extraction, currentUser,
				new ReplanPlanner(search, travel, ReplanFixtures.realEngine()));
		given(currentUser.require()).willReturn(new CurrentUser(OWNER_ID, false));
		given(profileService.get(OWNER_ID)).willReturn(UserProfileResponseDto.empty());
		session = ReplanFixtures.session();
		given(sessionService.getOwnedSession(SESSION_ID)).willReturn(session);
		givenScenario(EditFixtures.scenario().completed(1, 2).build());
		search.respondWith(ReplanFixtures.poolWithFrozenPlaces());
	}

	// ---- 도우미 ----

	private void givenScenario(EditScenario newScenario) {
		this.scenario = newScenario;
		given(editService.loadEditable(JOURNEY_ID)).willAnswer(invocation -> {
			sequence.add("load");
			return newScenario.base();
		});
		given(editService.commit(eq(JOURNEY_ID), any(EditCommit.class))).willAnswer(invocation -> {
			sequence.add("commit");
			return newScenario.response();
		});
	}

	private static ReplanRequestDto proposeRequest(List<ReplanReason> codes, String text, String time) {
		return new ReplanRequestDto(codes, null, text, OffsetDateTime.parse(time), LAT, LNG);
	}

	private static ReplanConfirmRequestDto confirmRequest(List<ReplanReason> codes, String text, String time) {
		return new ReplanConfirmRequestDto(codes, null, text, OffsetDateTime.parse(time), LAT, LNG);
	}

	private static List<ReplanReason> codes(ReplanReason... values) {
		return Arrays.asList(values);
	}

	private void assertBusiness(Runnable action, ErrorCode code, String messageOrNull) {
		assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class, error -> {
			assertThat(error.errorCode()).isEqualTo(code);
			if (messageOrNull != null) {
				assertThat(error.getMessage()).isEqualTo(messageOrNull);
			}
		});
	}

	private void assertNoPortCalls() {
		assertThat(extraction.callCount()).as("interpretReplan").isZero();
		assertThat(search.callCount()).as("CandidateSearch").isZero();
		assertThat(travel.callCount()).as("TravelTimeService").isZero();
	}

	// =====================================================================
	// 제안 (EDT-05)
	// =====================================================================

	@Test
	@DisplayName("AC-RP-P2 코드가 있으면 interpretReplan 0회: 응답은 정규화된 reasonCodes·템플릿 문장·before/after 이고 저장(commit)은 없다")
	void proposeWithCodesDoesNotCallLlmAndDoesNotWrite() {
		ReplanProposalResponseDto response = orchestrator.propose(JOURNEY_ID,
				proposeRequest(codes(ReplanReason.ADD_REST, ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST), null,
						TIME_11_10));

		assertThat(extraction.callCount()).isZero();
		assertThat(response.reasonCodes()).containsExactly(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST);
		assertThat(response.reasonText()).isEqualTo(TEXT_REDUCE_WALK + " " + TEXT_ADD_REST);
		assertThat(response.before()).isEqualTo(scenario.response().items());
		assertThat(response.beforeTiming()).isEqualTo(scenario.response().timing());
		assertThat(response.after()).hasSizeGreaterThan(2);
		assertThat(response.after().get(0).itemId()).isEqualTo(101L);
		assertThat(response.after().get(response.after().size() - 1).itemId()).isNull();
		verify(editService, never()).commit(any(), any());
		verify(editService, times(1)).loadEditable(JOURNEY_ID);
		assertThat(sequence.entries()).containsExactly("load", "search", "travel");
	}

	@Test
	@DisplayName("AC-RP-P2 코드가 있으면 reasonText 를 함께 보내도 interpretReplan 은 0회이다")
	void proposeWithCodesAndTextDoesNotCallLlm() {
		orchestrator.propose(JOURNEY_ID, proposeRequest(codes(ReplanReason.DELAY), SECRET_TEXT, TIME_11_10));

		assertThat(extraction.callCount()).isZero();
	}

	@Test
	@DisplayName("AC-RP-P2 코드 없이 텍스트만 있으면 interpretReplan 정확히 1회(트랜잭션 밖), 해석 결과가 정규화되어 reasonCodes 로 돌아온다")
	void proposeWithTextOnlyCallsLlmOnce() {
		extraction.respondWith(ReplanReason.ADD_REST, ReplanReason.REDUCE_WALK);

		ReplanProposalResponseDto response = orchestrator.propose(JOURNEY_ID,
				proposeRequest(null, "  " + SECRET_TEXT + "  ", TIME_11_10));

		assertThat(extraction.calls()).hasSize(1);
		assertThat(extraction.calls().get(0).reasonText()).isEqualTo(SECRET_TEXT);
		assertThat(extraction.calls().get(0).transactionActive()).isFalse();
		assertThat(extraction.extractCallCount()).isZero();
		assertThat(response.reasonCodes()).containsExactly(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST);
		assertThat(response.reasonText()).isEqualTo(TEXT_REDUCE_WALK + " " + TEXT_ADD_REST);
		assertThat(sequence.entries()).containsExactly("load", "interpret", "search", "travel");
	}

	@Test
	@DisplayName("AC-RP-P2 reasonCodes 가 빈 목록이고 텍스트가 있어도 해석은 1회다")
	void proposeWithEmptyCodesAndTextCallsLlmOnce() {
		extraction.respondWith(ReplanReason.DELAY);

		orchestrator.propose(JOURNEY_ID, proposeRequest(List.of(), SECRET_TEXT, TIME_11_10));

		assertThat(extraction.callCount()).isEqualTo(1);
	}

	@Test
	@DisplayName("AC-RP-P9 해석 결과가 빈 목록이면 400 MSG_NOT_UNDERSTOOD 이고 후보 검색·이동시간 호출이 0회다")
	void emptyInterpretationIsRejected() {
		extraction.respondWith(List.of());

		assertBusiness(() -> orchestrator.propose(JOURNEY_ID, proposeRequest(null, SECRET_TEXT, TIME_11_10)),
				ErrorCode.INVALID_REQUEST, MSG_NOT_UNDERSTOOD);

		assertThat(extraction.callCount()).isEqualTo(1);
		assertThat(search.callCount()).isZero();
		assertThat(travel.callCount()).isZero();
	}

	@Test
	@DisplayName("AC-RP-P9 해석 결과가 UNAVAILABLE 뿐이면 400 MSG_UNAVAILABLE 이고 포트 호출이 0회다")
	void unavailableOnlyInterpretationIsRejected() {
		extraction.respondWith(ReplanReason.UNAVAILABLE);

		assertBusiness(() -> orchestrator.propose(JOURNEY_ID, proposeRequest(null, SECRET_TEXT, TIME_11_10)),
				ErrorCode.INVALID_REQUEST, MSG_UNAVAILABLE);

		assertThat(search.callCount()).isZero();
		assertThat(travel.callCount()).isZero();
	}

	@Test
	@DisplayName("AC-RP-P9 [UNAVAILABLE, REDUCE_WALK] 는 UNAVAILABLE 을 제외하고 진행하며 null 원소·중복은 제거된다")
	void interpretationIsSanitized() {
		extraction.respondWith(ReplanReason.UNAVAILABLE, null, ReplanReason.REDUCE_WALK, ReplanReason.REDUCE_WALK);

		ReplanProposalResponseDto response = orchestrator.propose(JOURNEY_ID,
				proposeRequest(null, SECRET_TEXT, TIME_11_10));

		assertThat(response.reasonCodes()).containsExactly(ReplanReason.REDUCE_WALK);
		assertThat(response.reasonText()).isEqualTo(TEXT_REDUCE_WALK);
	}

	@Test
	@DisplayName("AC-RP-P8 interpretReplan 이 LLM_CALL_FAILED 를 던지면 그대로 전파되고 후보 검색·이동시간 호출이 0회, 저장도 없다")
	void llmFailureIsPropagated() {
		BusinessException failure = new BusinessException(ErrorCode.LLM_CALL_FAILED);
		extraction.failWith(failure);

		assertThatThrownBy(() -> orchestrator.propose(JOURNEY_ID, proposeRequest(null, SECRET_TEXT, TIME_11_10)))
				.isSameAs(failure);

		assertThat(search.callCount()).isZero();
		assertThat(travel.callCount()).isZero();
		verify(editService, never()).commit(any(), any());
	}

	// ---- V8: 값싼 검증이 먼저 ----

	static Stream<Arguments> cheapShapeFailures() {
		return Stream.of(
				Arguments.of("코드·텍스트 없음", null, null, MSG_NO_REASON),
				Arguments.of("빈 목록·공백 텍스트", List.of(), "   ", MSG_NO_REASON),
				Arguments.of("UNAVAILABLE 명시", List.of(ReplanReason.UNAVAILABLE), null, MSG_UNAVAILABLE),
				Arguments.of("UNAVAILABLE 가 섞임", List.of(ReplanReason.REDUCE_WALK, ReplanReason.UNAVAILABLE), "텍스트",
						MSG_UNAVAILABLE));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("cheapShapeFailures")
	@DisplayName("AC-RP-V8 교차 필드 검증 실패는 Journey 를 읽기 전에 400 이고 서비스·세션·프로필·포트 호출이 모두 0회다(제안·확정)")
	void shapeFailuresHappenBeforeAnyRead(String label, List<ReplanReason> reasonCodes, String text, String message) {
		assertBusiness(() -> orchestrator.propose(JOURNEY_ID, proposeRequest(reasonCodes, text, TIME_11_10)),
				ErrorCode.INVALID_REQUEST, message);
		assertBusiness(() -> orchestrator.confirm(JOURNEY_ID, confirmRequest(reasonCodes, text, TIME_11_10)),
				ErrorCode.INVALID_REQUEST, message);

		verifyNoInteractions(editService, sessionService, profileService);
		assertNoPortCalls();
	}

	// ---- F7·F8: currentTime 검증 ----

	@Test
	@DisplayName("AC-RP-F8 currentTime 의 날짜(Asia/Seoul)가 일정 날짜와 다르면 400 MSG_OTHER_DATE 이고 interpretReplan·후보 검색·이동시간 호출이 0회다")
	void otherDateIsRejected() {
		assertBusiness(() -> orchestrator.propose(JOURNEY_ID,
				proposeRequest(codes(ReplanReason.DELAY), null, "2026-10-18T09:00:00+09:00")),
				ErrorCode.INVALID_REQUEST, MSG_OTHER_DATE);
		assertBusiness(() -> orchestrator.confirm(JOURNEY_ID,
				confirmRequest(null, SECRET_TEXT, "2026-10-18T09:00:00+09:00")), ErrorCode.INVALID_REQUEST,
				MSG_OTHER_DATE);

		assertNoPortCalls();
		verify(editService, never()).commit(any(), any());
	}

	@Test
	@DisplayName("AC-RP-F8 Z 오프셋의 같은 순간도 Seoul 기준으로 판정한다: 2026-10-16T14:59Z(=23:59 KST 전날)는 거절, 15:00Z(=00:00 KST)는 통과")
	void dateIsJudgedInSeoulTime() {
		givenScenario(EditFixtures.scenario().build());

		assertBusiness(() -> orchestrator.propose(JOURNEY_ID,
				proposeRequest(codes(ReplanReason.DELAY), null, "2026-10-16T14:59:00Z")), ErrorCode.INVALID_REQUEST,
				MSG_OTHER_DATE);
		ReplanProposalResponseDto accepted = orchestrator.propose(JOURNEY_ID,
				proposeRequest(codes(ReplanReason.DELAY), null, "2026-10-16T15:00:00Z"));

		assertThat(accepted.after()).isNotEmpty();
	}

	@Test
	@DisplayName("AC-RP-F7 마지막 동결 항목(출발 10:55)보다 이른 currentTime 은 400 MSG_BEFORE_FROZEN 이고 같은 시각(10:55)은 허용된다")
	void currentTimeBeforeFrozenDepartureIsRejected() {
		assertBusiness(() -> orchestrator.propose(JOURNEY_ID,
				proposeRequest(codes(ReplanReason.DELAY), null, "2026-10-17T10:54:00+09:00")),
				ErrorCode.INVALID_REQUEST, MSG_BEFORE_FROZEN);
		assertNoPortCalls();

		ReplanProposalResponseDto equalTime = orchestrator.propose(JOURNEY_ID,
				proposeRequest(codes(ReplanReason.DELAY), null, "2026-10-17T10:55:00+09:00"));

		assertThat(equalTime.after()).hasSizeGreaterThan(2);
	}

	@Test
	@DisplayName("AC-RP-F7 완료 항목이 없으면(전체 재계획) 이 검사가 없어 출발 시각(08:00)보다 이른 같은 날 07:00 도 허용된다")
	void fullReplanHasNoFrozenTimeCheck() {
		givenScenario(EditFixtures.scenario().build());
		search.respondWith(ReplanFixtures.richPool());

		ReplanProposalResponseDto response = orchestrator.propose(JOURNEY_ID,
				proposeRequest(codes(ReplanReason.DELAY), null, "2026-10-17T07:00:00+09:00"));

		assertThat(response.after()).isNotEmpty();
		assertThat(response.afterTiming().departureTime()).isEqualTo(ReplanFixtures.at("07:00"));
	}

	@Test
	@DisplayName("에러 순서 ⑦ → ⑧: 날짜가 다르면 세션이 없어도 400 MSG_OTHER_DATE 가 먼저다")
	void windowCheckPrecedesSessionLookup() {
		doThrow(new BusinessException(ErrorCode.SESSION_NOT_FOUND)).when(sessionService).getOwnedSession(SESSION_ID);

		assertBusiness(() -> orchestrator.propose(JOURNEY_ID,
				proposeRequest(codes(ReplanReason.DELAY), null, "2026-10-18T09:00:00+09:00")),
				ErrorCode.INVALID_REQUEST, MSG_OTHER_DATE);
	}

	// ---- 404·403·409·세션 ----

	static Stream<Arguments> loadFailures() {
		return Stream.of(
				Arguments.of(ErrorCode.JOURNEY_NOT_FOUND),
				Arguments.of(ErrorCode.FORBIDDEN),
				Arguments.of(ErrorCode.INVALID_STATUS_TRANSITION));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("loadFailures")
	@DisplayName("AC-RP-W3·A6 loadEditable 의 404·403·409 는 그대로 전파되고 세션·프로필·LLM·후보 검색·이동시간 호출이 0회다")
	void loadFailuresArePropagated(ErrorCode code) {
		BusinessException failure = new BusinessException(code);
		doThrow(failure).when(editService).loadEditable(JOURNEY_ID);

		assertThatThrownBy(() -> orchestrator.propose(JOURNEY_ID,
				proposeRequest(null, SECRET_TEXT, TIME_11_10))).isSameAs(failure);
		assertThatThrownBy(() -> orchestrator.confirm(JOURNEY_ID,
				confirmRequest(codes(ReplanReason.DELAY), null, TIME_11_10))).isSameAs(failure);

		verifyNoInteractions(sessionService, profileService);
		assertNoPortCalls();
		verify(editService, never()).commit(any(), any());
	}

	@Test
	@DisplayName("AC-RP-K5 Journey 에 세션이 없으면(sessionId=null) 404 SESSION_NOT_FOUND 이고 포트 호출이 0회다")
	void journeyWithoutSessionIsNotFound() {
		givenScenario(EditFixtures.scenario().completed(1, 2).session(null).build());

		assertBusiness(() -> orchestrator.propose(JOURNEY_ID, proposeRequest(null, SECRET_TEXT, TIME_11_10)),
				ErrorCode.SESSION_NOT_FOUND, null);

		assertNoPortCalls();
	}

	@Test
	@DisplayName("AC-RP-K5 getOwnedSession 이 SESSION_NOT_FOUND·FORBIDDEN 을 던지면 그대로 전파되고 포트 호출이 0회다")
	void sessionLookupFailuresArePropagated() {
		BusinessException notFound = new BusinessException(ErrorCode.SESSION_NOT_FOUND);
		doThrow(notFound).when(sessionService).getOwnedSession(SESSION_ID);

		assertThatThrownBy(() -> orchestrator.propose(JOURNEY_ID,
				proposeRequest(null, SECRET_TEXT, TIME_11_10))).isSameAs(notFound);
		assertNoPortCalls();

		BusinessException forbidden = new BusinessException(ErrorCode.FORBIDDEN);
		doThrow(forbidden).when(sessionService).getOwnedSession(SESSION_ID);
		assertThatThrownBy(() -> orchestrator.confirm(JOURNEY_ID,
				confirmRequest(codes(ReplanReason.DELAY), null, TIME_11_10))).isSameAs(forbidden);
		assertNoPortCalls();
		verify(editService, never()).commit(any(), any());
	}

	// ---- 컨텍스트 조립 (목 planner) ----

	private ReplanPlan scriptedPlan() {
		JourneyResponseDto journey = scenario.response();
		EditCommit commit = new EditCommit(scenario.base().fingerprint(), EditType.REPLAN, List.of(), 5, false, 6,
				true, 2, List.of(), List.of(ReplanReason.DELAY), "텍스트", null);
		return new ReplanPlan(journey.items(), journey.items(), journey.timing(), journey.timing(),
				List.of(ReplanReason.DELAY), "문장", commit);
	}

	@Test
	@DisplayName("AC-RP-P3 계산 컨텍스트: 읽은 일정·세션·프로필 체력·정규화된 코드·trim 된 텍스트·현재 시각·현재 위치가 planner 에 그대로 간다")
	void contextIsAssembledForThePlanner() {
		ReplanPlanner planner = mock(ReplanPlanner.class);
		ReplanPlan plan = scriptedPlan();
		given(planner.plan(any(ReplanContext.class))).willReturn(plan);
		given(profileService.get(OWNER_ID)).willReturn(new UserProfileResponseDto(OWNER_ID, StaminaLevel.LIGHT, null,
				null, null, null, null));
		ReplanOrchestrator withMockPlanner = new ReplanOrchestrator(editService, sessionService, profileService,
				extraction, currentUser, planner);

		ReplanProposalResponseDto response = withMockPlanner.propose(JOURNEY_ID,
				proposeRequest(codes(ReplanReason.WEATHER, ReplanReason.ADD_REST), " 비가 와요 ", TIME_11_10));

		ArgumentCaptor<ReplanContext> captor = ArgumentCaptor.forClass(ReplanContext.class);
		verify(planner).plan(captor.capture());
		ReplanContext context = captor.getValue();
		assertThat(context.base()).isEqualTo(scenario.base());
		assertThat(context.session()).isSameAs(session);
		assertThat(context.staminaOrNull()).isEqualTo(StaminaLevel.LIGHT);
		assertThat(context.codes()).containsExactly(ReplanReason.ADD_REST, ReplanReason.WEATHER);
		assertThat(context.reasonTextOrNull()).isEqualTo("비가 와요");
		assertThat(context.currentTime().toInstant()).isEqualTo(OffsetDateTime.parse(TIME_11_10).toInstant());
		assertThat(context.currentPoint()).isEqualTo(new GeoPointDto(LAT, LNG));
		assertThat(response).isEqualTo(new ReplanProposalResponseDto(plan.beforeItems(), plan.afterItems(),
				plan.beforeTiming(), plan.afterTiming(), plan.reasonText(), plan.codes()));
	}

	@Test
	@DisplayName("프로필 행이 없어도(체력 null) 진행한다: staminaOrNull=null")
	void missingProfileMeansNullStamina() {
		ReplanPlanner planner = mock(ReplanPlanner.class);
		given(planner.plan(any(ReplanContext.class))).willReturn(scriptedPlan());
		ReplanOrchestrator withMockPlanner = new ReplanOrchestrator(editService, sessionService, profileService,
				extraction, currentUser, planner);

		withMockPlanner.propose(JOURNEY_ID, proposeRequest(codes(ReplanReason.DELAY), null, TIME_11_10));

		ArgumentCaptor<ReplanContext> captor = ArgumentCaptor.forClass(ReplanContext.class);
		verify(planner).plan(captor.capture());
		assertThat(captor.getValue().staminaOrNull()).isNull();
	}

	// =====================================================================
	// 확정 (EDT-06)
	// =====================================================================

	@Test
	@DisplayName("AC-RP-P3·A1 확정: 제안과 같은 계산 결과의 commit 을 JourneyEditService.commit 에 1회 넘기고 그 응답을 돌려준다(계산 → 쓰기 순서)")
	void confirmCommitsTheSameCalculation() {
		List<ReplanReason> reasonCodes = codes(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST);
		ReplanProposalResponseDto proposal = orchestrator.propose(JOURNEY_ID,
				proposeRequest(reasonCodes, null, TIME_11_10));

		JourneyResponseDto response = orchestrator.confirm(JOURNEY_ID, confirmRequest(reasonCodes, null, TIME_11_10));

		ArgumentCaptor<EditCommit> captor = ArgumentCaptor.forClass(EditCommit.class);
		verify(editService, times(1)).commit(eq(JOURNEY_ID), captor.capture());
		EditCommit commit = captor.getValue();
		assertThat(response).isEqualTo(scenario.response());
		assertThat(commit.editType()).isEqualTo(EditType.REPLAN);
		assertThat(commit.reasonCodes()).isEqualTo(proposal.reasonCodes());
		assertThat(commit.reasonText()).isNull();
		assertThat(commit.baseFingerprint()).isEqualTo(scenario.base().fingerprint());
		assertThat(commit.items()).hasSameSizeAs(proposal.after());
		for (int index = 0; index < commit.items().size(); index++) {
			EditCommitItem line = commit.items().get(index);
			var shown = proposal.after().get(index);
			assertThat(line.keptItemId()).as("seq %d", index + 1).isEqualTo(shown.itemId());
			assertThat(line.placeRefId()).isEqualTo(shown.placeRefId());
			assertThat(line.arrivalTime()).isEqualTo(shown.arrivalTime());
			assertThat(line.departureTime()).isEqualTo(shown.departureTime());
			assertThat(line.durationMin()).isEqualTo(shown.durationMin());
			assertThat(line.travelTimeToNextMin()).isEqualTo(shown.travelTimeToNextMin());
			assertThat(line.addedVia()).isEqualTo(shown.addedVia());
		}
		assertThat(commit.firstChangedIndex()).isEqualTo(2);
		assertThat(commit.returnTravelMin()).isEqualTo(proposal.afterTiming().returnTravelMin());
		assertThat(sequence.entries()).containsExactly("load", "search", "travel", "load", "search", "travel",
				"commit");
	}

	@Test
	@DisplayName("AC-RP-P4·A2 확정에 텍스트만 보내면 해석을 1회 다시 부르고, 이력에는 정규화된 코드와 요청 텍스트(trim)가 담긴다")
	void confirmWithTextOnlyInterpretsAgain() {
		extraction.respondWith(ReplanReason.ADD_REST, ReplanReason.REDUCE_WALK);

		orchestrator.confirm(JOURNEY_ID, confirmRequest(null, "  " + SECRET_TEXT + " ", TIME_11_10));

		assertThat(extraction.callCount()).isEqualTo(1);
		ArgumentCaptor<EditCommit> captor = ArgumentCaptor.forClass(EditCommit.class);
		verify(editService).commit(eq(JOURNEY_ID), captor.capture());
		assertThat(captor.getValue().reasonCodes()).containsExactly(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST);
		assertThat(captor.getValue().reasonText()).isEqualTo(SECRET_TEXT);
		assertThat(sequence.entries()).containsExactly("load", "interpret", "search", "travel", "commit");
	}

	@Test
	@DisplayName("AC-RP-P2 확정 요청에 reasonCodes 가 있으면 interpretReplan 0회(제안 응답의 reasonCodes 를 그대로 보낸 경우)")
	void confirmWithCodesDoesNotCallLlm() {
		orchestrator.confirm(JOURNEY_ID, confirmRequest(codes(ReplanReason.DELAY), SECRET_TEXT, TIME_11_10));

		assertThat(extraction.callCount()).isZero();
		ArgumentCaptor<EditCommit> captor = ArgumentCaptor.forClass(EditCommit.class);
		verify(editService).commit(eq(JOURNEY_ID), captor.capture());
		assertThat(captor.getValue().reasonText()).as("이력용 사용자 원문은 코드가 있어도 보관한다").isEqualTo(SECRET_TEXT);
	}

	@Test
	@DisplayName("AC-RP-A5 commit 이 EDIT_CONFLICT 를 던지면 그대로 전파되고 재시도하지 않는다(commit 1회)")
	void editConflictIsPropagatedWithoutRetry() {
		BusinessException conflict = new BusinessException(ErrorCode.EDIT_CONFLICT);
		doThrow(conflict).when(editService).commit(eq(JOURNEY_ID), any(EditCommit.class));

		assertThatThrownBy(() -> orchestrator.confirm(JOURNEY_ID,
				confirmRequest(codes(ReplanReason.DELAY), null, TIME_11_10))).isSameAs(conflict);

		verify(editService, times(1)).commit(eq(JOURNEY_ID), any(EditCommit.class));
		assertThat(search.callCount()).isEqualTo(1);
		assertThat(travel.callCount()).isEqualTo(1);
	}

	@Test
	@DisplayName("AC-RP-K1·K7 후보 0건·이동시간 실패면 확정은 commit 을 부르지 않는다(DB 불변)")
	void failuresBeforeWriteNeverCommit() {
		search.respondWith(List.of());
		assertBusiness(() -> orchestrator.confirm(JOURNEY_ID,
				confirmRequest(codes(ReplanReason.DELAY), null, TIME_11_10)), ErrorCode.INVALID_REQUEST,
				ReplanFixtures.MSG_NO_CANDIDATE);

		search.respondWith(ReplanFixtures.poolWithFrozenPlaces());
		travel.failWith(new BusinessException(ErrorCode.ROUTE_CALL_FAILED));
		assertBusiness(() -> orchestrator.confirm(JOURNEY_ID,
				confirmRequest(codes(ReplanReason.DELAY), null, TIME_11_10)), ErrorCode.ROUTE_CALL_FAILED, null);

		verify(editService, never()).commit(any(), any());
	}

	// ---- 호출 환경·개인정보 ----

	@Test
	@DisplayName("AC-RP-P5 외부 호출(LLM·후보 검색·이동시간)은 트랜잭션 밖에서 이뤄진다(스텁이 호출 시점의 트랜잭션 여부를 기록)")
	void externalCallsRunOutsideTransactions() {
		extraction.respondWith(ReplanReason.DELAY);

		orchestrator.confirm(JOURNEY_ID, confirmRequest(null, SECRET_TEXT, TIME_11_10));

		assertThat(extraction.calls()).allMatch(call -> !call.transactionActive());
		assertThat(search.calls()).allMatch(call -> !call.transactionActive());
		assertThat(travel.calls()).allMatch(call -> !call.transactionActive());
	}

	@Test
	@DisplayName("AC-RP-W8 어떤 로그에도 현재 위치·자유 텍스트·출발지 좌표·userId·sessionId 가 남지 않는다(성공·실패 모두)")
	void logsDoNotContainSensitiveValues() {
		try (LogCapture logs = LogCapture.root()) {
			extraction.respondWith(ReplanReason.ADD_REST);
			orchestrator.propose(JOURNEY_ID, proposeRequest(null, SECRET_TEXT, TIME_11_10));
			orchestrator.confirm(JOURNEY_ID, confirmRequest(null, SECRET_TEXT, TIME_11_10));
			extraction.failWith(new BusinessException(ErrorCode.LLM_CALL_FAILED));
			assertThatThrownBy(() -> orchestrator.propose(JOURNEY_ID, proposeRequest(null, SECRET_TEXT, TIME_11_10)))
					.isInstanceOf(BusinessException.class);

			assertThat(logs.fullTexts()).isNotEmpty().noneMatch(text -> text.contains("35.5")
					|| text.contains("126.885") || text.contains(SECRET_TEXT) || text.contains("35.847")
					|| text.contains("127.13") || text.contains(OWNER_ID) || text.contains(SESSION_ID));
		}
	}
}
