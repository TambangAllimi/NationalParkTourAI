package com.npjourney.pipeline.orchestration;

import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.NO_CANDIDATE_CODE;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.ORIGIN_NAME;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.SESSION_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.USER_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.candidateSet;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.contractLikeResponse;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.plan;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.session;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.timeline;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.timelineWith;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.tripwire;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.window;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.RelaxationStage;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUser;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.engine.JourneyEngine;
import com.npjourney.pipeline.port.CandidateSearch;
import com.npjourney.pipeline.port.TravelTimeService;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.session.service.SessionConditionService;
import java.lang.reflect.Field;
import java.util.List;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.mockito.InOrder;

@DisplayName("JourneyOrchestrator (Spring 없음: 협력자 전부 Mockito mock)")
class JourneyOrchestratorTest {

	private static final String LOG_TIME_KEY = "journey.create.display_ms=";

	private SessionConditionService sessionService;
	private CurrentUserProvider currentUser;
	private CandidateSearch candidateSearch;
	private PlanInputAssembler planInputAssembler;
	private TravelTimeService travelTimeService;
	private JourneyEngine engine;
	private JourneyAssembler journeyAssembler;
	private JourneyService journeyService;
	private JourneyOrchestrator orchestrator;

	private SessionCondition session;
	private ScheduleWindow window;
	private CandidateSetDto candidateSet;
	private AssembledPlanInput plan;
	private TravelTimeMatrix matrix;
	private TimelineDto timeline;
	private Journey journey;
	private JourneyResponseDto response;

	@BeforeEach
	void setUp() {
		sessionService = mock(SessionConditionService.class);
		currentUser = mock(CurrentUserProvider.class);
		candidateSearch = mock(CandidateSearch.class);
		planInputAssembler = mock(PlanInputAssembler.class);
		travelTimeService = mock(TravelTimeService.class);
		engine = mock(JourneyEngine.class);
		journeyAssembler = mock(JourneyAssembler.class);
		journeyService = mock(JourneyService.class);
		orchestrator = new JourneyOrchestrator(sessionService, currentUser, candidateSearch, planInputAssembler,
				travelTimeService, engine, journeyAssembler, journeyService);

		session = session().build();
		window = window();
		candidateSet = candidateSet(ParkName.NAEJANGSAN);
		plan = plan(TransportType.PRIVATE_CAR);
		matrix = TravelTimeMatrix.empty();
		timeline = timeline();
		journey = mock(Journey.class);
		response = contractLikeResponse();
		givenHappyPath(session);
	}

	private void givenHappyPath(SessionCondition owned) {
		given(sessionService.getOwnedSession(SESSION_ID)).willReturn(owned);
		given(currentUser.require()).willReturn(new CurrentUser(USER_ID, true));
		given(planInputAssembler.resolveWindow(owned)).willReturn(window);
		given(candidateSearch.search(owned)).willReturn(candidateSet);
		given(planInputAssembler.assemble(owned, USER_ID, window, candidateSet.candidates())).willReturn(plan);
		given(travelTimeService.buildMatrix(plan.input().origin(), plan.input().candidates(),
				plan.input().transport())).willReturn(matrix);
		given(engine.plan(plan.input(), matrix)).willReturn(timeline);
		given(journeyAssembler.assemble(owned, window, plan, timeline)).willReturn(journey);
		given(journeyService.save(journey, USER_ID, SESSION_ID)).willReturn(response);
	}

	private void verifyNothingAfterCandidateSearch() {
		verify(planInputAssembler, never()).assemble(any(), any(), any(), any());
		verifyNoInteractions(travelTimeService, engine, journeyAssembler, journeyService);
	}

	@Test
	@DisplayName("AC-O1 순서·인자: getOwnedSession → require → resolveWindow → search → assemble → buildMatrix → plan → JourneyAssembler → save, 반환값은 save 결과")
	void callsCollaboratorsInOrder() {
		JourneyResponseDto result = orchestrator.create(SESSION_ID);

		InOrder order = inOrder(sessionService, currentUser, planInputAssembler, candidateSearch, travelTimeService,
				engine, journeyAssembler, journeyService);
		order.verify(sessionService).getOwnedSession(SESSION_ID);
		order.verify(currentUser).require();
		order.verify(planInputAssembler).resolveWindow(session);
		order.verify(candidateSearch).search(session);
		order.verify(planInputAssembler).assemble(session, USER_ID, window, candidateSet.candidates());
		order.verify(travelTimeService).buildMatrix(plan.input().origin(), plan.input().candidates(),
				plan.input().transport());
		order.verify(engine).plan(plan.input(), matrix);
		order.verify(journeyAssembler).assemble(session, window, plan, timeline);
		order.verify(journeyService).save(journey, USER_ID, SESSION_ID);
		assertThat(result).isSameAs(response);
	}

	@Test
	@DisplayName("AC-O1 search 에 넘긴 세션은 getOwnedSession 이 돌려준 인스턴스와 같다")
	void passesTheOwnedSessionInstanceToCandidateSearch() {
		orchestrator.create(SESSION_ID);

		verify(candidateSearch).search(org.mockito.ArgumentMatchers.same(session));
	}

	@Test
	@DisplayName("AC-O10 정상 흐름에서 Step E(ReasonGeneration)와 상호작용이 없다")
	void doesNotRunStepE() {
		assertThatCode(() -> orchestrator.create(SESSION_ID)).doesNotThrowAnyException();
		assertThat(declaredFieldTypeNames()).noneMatch(name -> name.endsWith("ReasonGeneration"));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(value = ErrorCode.class, names = {"SESSION_NOT_FOUND", "FORBIDDEN"})
	@DisplayName("AC-O2 getOwnedSession 이 BusinessException 을 던지면 그대로 전파하고 다른 협력자는 호출되지 않는다")
	void propagatesSessionErrors(ErrorCode code) {
		BusinessException failure = new BusinessException(code);
		given(sessionService.getOwnedSession(SESSION_ID)).willThrow(failure);

		assertThatThrownBy(() -> orchestrator.create(SESSION_ID)).isSameAs(failure);

		verifyNoInteractions(currentUser, candidateSearch, planInputAssembler, travelTimeService, engine,
				journeyAssembler, journeyService);
	}

	@Test
	@DisplayName("AC-O3 resolveWindow 가 BusinessException 이면 그대로 전파하고 search 는 호출되지 않는다")
	void propagatesWindowErrorBeforeSearch() {
		BusinessException failure = new BusinessException(ErrorCode.INVALID_REQUEST,
				PlanInputAssembler.INVALID_WINDOW_MESSAGE);
		given(planInputAssembler.resolveWindow(session)).willThrow(failure);

		assertThatThrownBy(() -> orchestrator.create(SESSION_ID)).isSameAs(failure);

		verifyNoInteractions(candidateSearch, travelTimeService, engine, journeyAssembler, journeyService);
	}

	@ParameterizedTest(name = "[{index}] stage={0}")
	@EnumSource(value = RelaxationStage.class, names = {"THEME_FALLBACK", "ALL_CONDITIONS", "WITHOUT_COMPANION"})
	@DisplayName("AC-O4 candidates 가 비면 stage 와 무관하게 BusinessException(NO_CANDIDATE_CODE, NO_CANDIDATE_MESSAGE), 이후 단계 호출 0")
	void rejectsEmptyCandidates(RelaxationStage stage) {
		given(candidateSearch.search(session)).willReturn(new CandidateSetDto(List.of(), stage, List.of(10L, 20L)));

		assertThatThrownBy(() -> orchestrator.create(SESSION_ID))
				.isInstanceOfSatisfying(BusinessException.class, e -> {
					assertThat(e.errorCode()).isEqualTo(NO_CANDIDATE_CODE);
					assertThat(e.getMessage()).isEqualTo(JourneyOrchestrator.NO_CANDIDATE_MESSAGE);
				});

		verifyNothingAfterCandidateSearch();
	}

	@Test
	@DisplayName("AC-O5 slots 가 비면 BusinessException(INVALID_REQUEST, EMPTY_TIMELINE_MESSAGE), JourneyAssembler·save 호출 0")
	void rejectsEmptyTimeline() {
		given(engine.plan(plan.input(), matrix)).willReturn(timelineWith(List.of()));

		assertThatThrownBy(() -> orchestrator.create(SESSION_ID))
				.isInstanceOfSatisfying(BusinessException.class, e -> {
					assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST);
					assertThat(e.getMessage()).isEqualTo(JourneyOrchestrator.EMPTY_TIMELINE_MESSAGE);
				});

		verifyNoInteractions(journeyAssembler, journeyService);
	}

	@Test
	@DisplayName("AC-O6 engine.plan 의 IllegalStateException 은 변환·catch 없이 그대로 전파, save 0")
	void propagatesEngineIllegalState() {
		IllegalStateException failure = new IllegalStateException("행렬 구간 누락");
		given(engine.plan(plan.input(), matrix)).willThrow(failure);

		assertThatThrownBy(() -> orchestrator.create(SESSION_ID)).isSameAs(failure);

		verifyNoInteractions(journeyAssembler, journeyService);
	}

	@Test
	@DisplayName("AC-O7 buildMatrix 의 ROUTE_CALL_FAILED 는 그대로 전파, plan 호출 0")
	void propagatesRouteCallFailure() {
		BusinessException failure = new BusinessException(ErrorCode.ROUTE_CALL_FAILED);
		given(travelTimeService.buildMatrix(plan.input().origin(), plan.input().candidates(),
				plan.input().transport())).willThrow(failure);

		assertThatThrownBy(() -> orchestrator.create(SESSION_ID)).isSameAs(failure);

		verifyNoInteractions(engine, journeyAssembler, journeyService);
	}

	@Test
	@DisplayName("AC-O8 tripwire 세션(getUser/getTheme 접근 시 AssertionError)으로 전체 흐름이 통과한다")
	void doesNotTouchLazyAssociations() {
		SessionCondition guarded = tripwire(session().build());
		givenHappyPath(guarded);

		assertThatCode(() -> orchestrator.create(SESSION_ID)).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("AC-O9 구조: Repository·EntityManager·PlatformTransactionManager·ReasonGeneration 타입 필드가 없다")
	void hasNoPersistenceOrStepEDependencies() {
		assertThat(declaredFieldTypeNames()).isNotEmpty().noneMatch(name -> name.endsWith("Repository")
				|| name.endsWith("EntityManager") || name.endsWith("PlatformTransactionManager")
				|| name.endsWith("ReasonGeneration"));
	}

	private List<String> declaredFieldTypeNames() {
		return java.util.Arrays.stream(JourneyOrchestrator.class.getDeclaredFields())
				.map(Field::getType)
				.map(Class::getName)
				.toList();
	}

	@Test
	@DisplayName("AC-O4·O5·C1 메시지 상수는 서로 구분되는 키워드(후보 장소/방문할 수 있는 장소/종료 시각)를 가진다")
	void messagesAreDistinguishable() {
		assertThat(JourneyOrchestrator.NO_CANDIDATE_MESSAGE).contains("후보 장소")
				.doesNotContain("방문할 수 있는 장소").doesNotContain("종료 시각");
		assertThat(JourneyOrchestrator.EMPTY_TIMELINE_MESSAGE).contains("방문할 수 있는 장소")
				.doesNotContain("후보 장소").doesNotContain("종료 시각");
		assertThat(PlanInputAssembler.INVALID_WINDOW_MESSAGE).contains("종료 시각")
				.doesNotContain("후보 장소").doesNotContain("방문할 수 있는 장소");
		assertThat(JourneyOrchestrator.NO_CANDIDATE_MESSAGE)
				.isEqualTo("조건에 맞는 후보 장소를 찾을 수 없습니다. 조건을 바꿔 다시 시도해 주세요.");
		assertThat(JourneyOrchestrator.EMPTY_TIMELINE_MESSAGE)
				.isEqualTo("가용 시간 안에 방문할 수 있는 장소가 없습니다. 시간을 늘려 다시 시도해 주세요.");
		assertThat(PlanInputAssembler.INVALID_WINDOW_MESSAGE).isEqualTo("가용 시간의 종료 시각은 시작 시각보다 늦어야 합니다.");
	}

	@Test
	@DisplayName("AC-L1 정상 호출은 INFO 정확히 1줄: journey.create.display_ms=<정수> journeyId=<uuid> items=3, 사용자·좌표·출발지 없음")
	void logsOneInfoLineOnSuccess() {
		try (LogCapture logs = LogCapture.of(JourneyOrchestrator.class)) {
			orchestrator.create(SESSION_ID);

			List<ILoggingEvent> infos = logs.events().stream().filter(event -> event.getLevel() == Level.INFO).toList();
			assertThat(infos).hasSize(1);
			String line = infos.get(0).getFormattedMessage();
			Matcher timeMatcher = Pattern.compile(Pattern.quote(LOG_TIME_KEY) + "(\\d+)").matcher(line);
			assertThat(timeMatcher.find()).as(line).isTrue();
			assertThat(line).contains("journeyId=" + response.journeyId()).contains("items=3");
			assertThat(logs.fullTexts()).noneMatch(text -> text.contains(USER_ID) || text.contains(SESSION_ID)
					|| text.contains(ORIGIN_NAME) || text.contains("35.847") || text.contains("127.13"));
			assertThat(logs.events()).noneMatch(event -> event.getLevel() == Level.WARN
					|| event.getLevel() == Level.ERROR);
		}
	}

	@Test
	@DisplayName("AC-L1 후보 없음: display_ms 줄 없음, WARN journey.create.rejected reason=NO_CANDIDATE stage candidates=0 fallbackThemeCount=2 1줄, ID 값 비노출")
	void logsWarnOnNoCandidate() {
		given(candidateSearch.search(session)).willReturn(
				new CandidateSetDto(List.of(), RelaxationStage.THEME_FALLBACK, List.of(7731L, 8842L)));
		try (LogCapture logs = LogCapture.of(JourneyOrchestrator.class)) {
			assertThatThrownBy(() -> orchestrator.create(SESSION_ID)).isInstanceOf(BusinessException.class);

			assertThat(logs.messages()).noneMatch(text -> text.contains(LOG_TIME_KEY));
			List<ILoggingEvent> warns = logs.eventsContaining("journey.create.rejected");
			assertThat(warns).hasSize(1);
			assertThat(warns.get(0).getLevel()).isEqualTo(Level.WARN);
			String line = warns.get(0).getFormattedMessage();
			assertThat(line).contains("reason=NO_CANDIDATE").contains("stage=THEME_FALLBACK")
					.contains("candidates=0").contains("fallbackThemeCount=2");
			assertThat(logs.fullTexts()).noneMatch(text -> text.contains("7731") || text.contains("8842")
					|| text.contains(USER_ID) || text.contains(SESSION_ID) || text.contains(ORIGIN_NAME));
		}
	}

	@Test
	@DisplayName("AC-L1 빈 타임라인: display_ms 줄 없음, WARN journey.create.rejected reason=EMPTY_TIMELINE 1줄")
	void logsWarnOnEmptyTimeline() {
		given(engine.plan(plan.input(), matrix)).willReturn(timelineWith(List.of()));
		try (LogCapture logs = LogCapture.of(JourneyOrchestrator.class)) {
			assertThatThrownBy(() -> orchestrator.create(SESSION_ID)).isInstanceOf(BusinessException.class);

			assertThat(logs.messages()).noneMatch(text -> text.contains(LOG_TIME_KEY));
			List<ILoggingEvent> warns = logs.eventsContaining("journey.create.rejected");
			assertThat(warns).hasSize(1);
			assertThat(warns.get(0).getLevel()).isEqualTo(Level.WARN);
			assertThat(warns.get(0).getFormattedMessage()).contains("reason=EMPTY_TIMELINE").contains("stage=");
			assertThat(logs.fullTexts()).noneMatch(text -> text.contains(USER_ID) || text.contains(SESSION_ID)
					|| text.contains(ORIGIN_NAME));
		}
	}

	@Test
	@DisplayName("AC-L1 후보 없음 WARN 은 stage 와 candidates 개수만 담는다")
	void warnCarriesStageAndCandidateCount() {
		given(candidateSearch.search(session))
				.willReturn(new CandidateSetDto(List.of(), RelaxationStage.ALL_CONDITIONS, List.of()));
		try (LogCapture logs = LogCapture.of(JourneyOrchestrator.class)) {
			assertThatThrownBy(() -> orchestrator.create(SESSION_ID)).isInstanceOf(BusinessException.class);

			assertThat(logs.eventsContaining("journey.create.rejected").get(0).getFormattedMessage())
					.contains("candidates=0").contains("stage=ALL_CONDITIONS");
		}
	}
}
