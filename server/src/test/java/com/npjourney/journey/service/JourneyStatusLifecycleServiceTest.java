package com.npjourney.journey.service;

import static com.npjourney.auth.support.BusinessAssertions.thrownBy;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.JOURNEY_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.SESSION_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.USER_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.storedJourney;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUser;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.dto.JourneySummaryResponseDto;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.pipeline.orchestration.OrchestrationFixtures;
import com.npjourney.record.entity.EventLog;
import com.npjourney.record.repository.EventLogRepository;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.session.repository.SessionConditionRepository;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.repository.AppUserRepository;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.JsonNode;

/**
 * JRN-04 changeStatus 의 진행중 1개 제한·종료 이벤트 서비스 계약(AC-MG-L1·L8·L10 단위, AC-MG-E9). Repository·협력자는
 * mock 이다. 기존 JourneyReadServiceTest 의 changeStatus 테스트는 그대로 두고, 새 호출(lockByUserId·existsBy…·
 * eventLogRepository.save·publishEvent)의 순서와 호출 조건만 여기서 확인한다.
 */
@DisplayName("JourneyService.changeStatus 진행중 제한·종료 이벤트 (Spring 없음: Repository·협력자 mock)")
class JourneyStatusLifecycleServiceTest {

	private static final String OTHER_USER_ID = "user-b";
	private static final String DEFAULT_MESSAGE = ErrorCode.INVALID_STATUS_TRANSITION.defaultMessage();

	private JourneyRepository journeyRepository;
	private AppUserRepository appUserRepository;
	private CurrentUserProvider currentUserProvider;
	private EventLogRepository eventLogRepository;
	private ApplicationEventPublisher eventPublisher;
	private JourneyService service;

	@BeforeEach
	void setUp() {
		journeyRepository = mock(JourneyRepository.class);
		appUserRepository = mock(AppUserRepository.class);
		currentUserProvider = mock(CurrentUserProvider.class);
		eventLogRepository = mock(EventLogRepository.class);
		eventPublisher = mock(ApplicationEventPublisher.class);
		service = new JourneyService(journeyRepository, appUserRepository, mock(SessionConditionRepository.class),
				currentUserProvider, eventLogRepository, eventPublisher);
		given(currentUserProvider.require()).willReturn(new CurrentUser(USER_ID, false));
	}

	// ---- 도우미 ----

	/** 소유자·세션이 있고 항목 3개를 가진 Journey. 상태는 current, 앞의 completedCount 개 항목은 완료 표시. */
	private static Journey journey(String ownerUserId, JourneyStatus current, int completedCount) {
		Journey journey = storedJourney();
		AppUser owner = AppUser.createGuest(ownerUserId);
		journey.assignOwner(owner, SessionCondition.create(SESSION_ID, owner));
		for (int index = 0; index < completedCount; index++) {
			journey.getItems().get(index).markCompleted();
		}
		advanceTo(journey, current);
		return journey;
	}

	private static void advanceTo(Journey journey, JourneyStatus target) {
		if (target == JourneyStatus.PLANNING) {
			return;
		}
		journey.changeStatus(JourneyStatus.IN_PROGRESS);
		if (target == JourneyStatus.COMPLETED) {
			journey.changeStatus(JourneyStatus.COMPLETED);
		}
	}

	private void givenLoaded(Journey journey) {
		given(journeyRepository.findWithItemsByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
	}

	private void verifyNoEventWritten() {
		verify(eventLogRepository, never()).save(any());
		verify(eventPublisher, never()).publishEvent((Object) any());
	}

	// ---- L10: 호출 순서 ----

	@Test
	@DisplayName("AC-MG-L10 시작 전이: require → lockByUserId(토큰 사용자) → findWithItemsByJourneyId → assertOwner → existsBy…(다른 진행중) → journey.changeStatus 순서다")
	void startCallsFollowTheContractOrder() {
		Journey journey = spy(journey(USER_ID, JourneyStatus.PLANNING, 0));
		givenLoaded(journey);

		service.changeStatus(JOURNEY_ID, JourneyStatus.IN_PROGRESS);

		InOrder order = inOrder(currentUserProvider, appUserRepository, journeyRepository, journey);
		order.verify(currentUserProvider).require();
		order.verify(appUserRepository).lockByUserId(USER_ID);
		order.verify(journeyRepository).findWithItemsByJourneyId(JOURNEY_ID);
		order.verify(currentUserProvider).assertOwner(USER_ID);
		order.verify(journeyRepository).existsByUser_UserIdAndStatusAndJourneyIdNot(USER_ID,
				JourneyStatus.IN_PROGRESS, JOURNEY_ID);
		order.verify(journey).changeStatus(JourneyStatus.IN_PROGRESS);
	}

	@Test
	@DisplayName("AC-MG-L10 lockByUserId 가 Optional.empty()(mock 기본값)를 돌려줘도 그 값으로 분기하지 않고 정상 진행한다")
	void emptyLockResultDoesNotChangeTheOutcome() {
		Journey journey = journey(USER_ID, JourneyStatus.PLANNING, 0);
		givenLoaded(journey);
		given(appUserRepository.lockByUserId(USER_ID)).willReturn(Optional.empty());

		JourneySummaryResponseDto result = service.changeStatus(JOURNEY_ID, JourneyStatus.IN_PROGRESS);

		verify(appUserRepository).lockByUserId(USER_ID);
		assertThat(result.status()).isEqualTo(JourneyStatus.IN_PROGRESS);
		assertThat(journey.getStatus()).isEqualTo(JourneyStatus.IN_PROGRESS);
	}

	@Test
	@DisplayName("AC-MG-L10 404: 잠금을 먼저 잡고(lockByUserId → find), 없는 Journey 는 JOURNEY_NOT_FOUND 이며 existsBy…·이벤트 저장·발행은 0회다")
	void notFoundLocksFirstThenStopsBeforeTheLimitCheck() {
		given(journeyRepository.findWithItemsByJourneyId(JOURNEY_ID)).willReturn(Optional.empty());

		BusinessException thrown = thrownBy(() -> service.changeStatus(JOURNEY_ID, JourneyStatus.IN_PROGRESS));

		assertThat(thrown.errorCode()).isEqualTo(ErrorCode.JOURNEY_NOT_FOUND);
		InOrder order = inOrder(appUserRepository, journeyRepository);
		order.verify(appUserRepository).lockByUserId(USER_ID);
		order.verify(journeyRepository).findWithItemsByJourneyId(JOURNEY_ID);
		verify(journeyRepository, never()).existsByUser_UserIdAndStatusAndJourneyIdNot(any(), any(), any());
		verifyNoEventWritten();
	}

	@Test
	@DisplayName("AC-MG-L10 403: 남의 Journey 는 요청자가 진행중이어도 FORBIDDEN 이고 잠금은 토큰 사용자 기준, existsBy…·changeStatus·이벤트는 0회다")
	void forbiddenLocksTokenUserThenStops() {
		Journey journey = spy(journey(OTHER_USER_ID, JourneyStatus.PLANNING, 0));
		givenLoaded(journey);
		given(journeyRepository.existsByUser_UserIdAndStatusAndJourneyIdNot(any(), any(), any())).willReturn(true);
		doThrow(new BusinessException(ErrorCode.FORBIDDEN)).when(currentUserProvider).assertOwner(OTHER_USER_ID);

		BusinessException thrown = thrownBy(() -> service.changeStatus(JOURNEY_ID, JourneyStatus.IN_PROGRESS));

		assertThat(thrown.errorCode()).isEqualTo(ErrorCode.FORBIDDEN);
		verify(appUserRepository).lockByUserId(USER_ID);
		verify(journeyRepository, never()).existsByUser_UserIdAndStatusAndJourneyIdNot(any(), any(), any());
		verify(journey, never()).changeStatus(any());
		assertThat(journey.getStatus()).isEqualTo(JourneyStatus.PLANNING);
		verifyNoEventWritten();
	}

	@Test
	@DisplayName("AC-MG-L10 소유자가 없는 Journey 도 FORBIDDEN 이고 existsBy…·이벤트는 0회다")
	void ownerlessJourneyIsForbiddenBeforeTheLimitCheck() {
		givenLoaded(storedJourney());
		given(journeyRepository.existsByUser_UserIdAndStatusAndJourneyIdNot(any(), any(), any())).willReturn(true);
		doThrow(new BusinessException(ErrorCode.FORBIDDEN)).when(currentUserProvider).assertOwner(null);

		BusinessException thrown = thrownBy(() -> service.changeStatus(JOURNEY_ID, JourneyStatus.IN_PROGRESS));

		assertThat(thrown.errorCode()).isEqualTo(ErrorCode.FORBIDDEN);
		verify(journeyRepository, never()).existsByUser_UserIdAndStatusAndJourneyIdNot(any(), any(), any());
		verifyNoEventWritten();
	}

	// ---- L1: 제한 ----

	@Test
	@DisplayName("AC-MG-L1 같은 사용자의 다른 Journey 가 진행중이면 시작은 INVALID_STATUS_TRANSITION '이미 진행 중인 여행이 있습니다.' 이고 상태는 계획중 그대로, 이벤트는 0회다")
	void startIsRejectedWhenAnotherJourneyIsInProgress() {
		Journey journey = spy(journey(USER_ID, JourneyStatus.PLANNING, 0));
		givenLoaded(journey);
		given(journeyRepository.existsByUser_UserIdAndStatusAndJourneyIdNot(USER_ID, JourneyStatus.IN_PROGRESS,
				JOURNEY_ID)).willReturn(true);

		BusinessException thrown = thrownBy(() -> service.changeStatus(JOURNEY_ID, JourneyStatus.IN_PROGRESS));

		assertThat(thrown.errorCode()).isEqualTo(ErrorCode.INVALID_STATUS_TRANSITION);
		assertThat(thrown.getMessage()).isEqualTo(JourneyService.ANOTHER_IN_PROGRESS_MESSAGE)
				.isEqualTo("이미 진행 중인 여행이 있습니다.");
		verify(journey, never()).changeStatus(any());
		assertThat(journey.getStatus()).isEqualTo(JourneyStatus.PLANNING);
		verifyNoEventWritten();
	}

	@Test
	@DisplayName("AC-MG-L1·E9 다른 진행중이 없으면 시작은 성공하고 종료 이벤트 행·발행은 0회다(시작은 이벤트를 만들지 않는다)")
	void startSucceedsWithoutEventWhenNothingElseIsRunning() {
		Journey journey = journey(USER_ID, JourneyStatus.PLANNING, 0);
		givenLoaded(journey);
		given(journeyRepository.existsByUser_UserIdAndStatusAndJourneyIdNot(USER_ID, JourneyStatus.IN_PROGRESS,
				JOURNEY_ID)).willReturn(false);

		JourneySummaryResponseDto result = service.changeStatus(JOURNEY_ID, JourneyStatus.IN_PROGRESS);

		assertThat(result.status()).isEqualTo(JourneyStatus.IN_PROGRESS);
		verify(journeyRepository, times(1)).existsByUser_UserIdAndStatusAndJourneyIdNot(USER_ID,
				JourneyStatus.IN_PROGRESS, JOURNEY_ID);
		verifyNoEventWritten();
	}

	// ---- L8: 기존 전이 규칙 유지 ----

	static Stream<Arguments> violations() {
		return Stream.of(
				Arguments.of(JourneyStatus.PLANNING, JourneyStatus.COMPLETED),
				Arguments.of(JourneyStatus.PLANNING, JourneyStatus.PLANNING),
				Arguments.of(JourneyStatus.IN_PROGRESS, JourneyStatus.IN_PROGRESS),
				Arguments.of(JourneyStatus.IN_PROGRESS, JourneyStatus.PLANNING),
				Arguments.of(JourneyStatus.COMPLETED, JourneyStatus.IN_PROGRESS),
				Arguments.of(JourneyStatus.COMPLETED, JourneyStatus.PLANNING),
				Arguments.of(JourneyStatus.COMPLETED, JourneyStatus.COMPLETED));
	}

	@ParameterizedTest(name = "[{index}] {0} → {1}")
	@MethodSource("violations")
	@DisplayName("AC-MG-L8·E9 기존 위반 전이는 다른 진행중이 있다고 stub 해도 기본 메시지의 INVALID_STATUS_TRANSITION 이고, 시작 확인(existsBy…)·이벤트 저장·발행은 0회다")
	void existingViolationsKeepTheDefaultMessageAndNeverCheckTheLimit(JourneyStatus current, JourneyStatus next) {
		Journey journey = journey(USER_ID, current, 0);
		givenLoaded(journey);
		given(journeyRepository.existsByUser_UserIdAndStatusAndJourneyIdNot(any(), any(), any())).willReturn(true);

		BusinessException thrown = thrownBy(() -> service.changeStatus(JOURNEY_ID, next));

		assertThat(thrown.errorCode()).isEqualTo(ErrorCode.INVALID_STATUS_TRANSITION);
		assertThat(thrown.getMessage()).isEqualTo(DEFAULT_MESSAGE);
		assertThat(journey.getStatus()).isEqualTo(current);
		verify(journeyRepository, never()).existsByUser_UserIdAndStatusAndJourneyIdNot(any(), any(), any());
		verifyNoEventWritten();
	}

	@Test
	@DisplayName("AC-MG-L10 시작이 아닌 정상 전이(진행중 → 종료)도 existsBy… 를 호출하지 않는다")
	void completionDoesNotCheckTheLimit() {
		givenLoaded(journey(USER_ID, JourneyStatus.IN_PROGRESS, 1));

		service.changeStatus(JOURNEY_ID, JourneyStatus.COMPLETED);

		verify(journeyRepository, never()).existsByUser_UserIdAndStatusAndJourneyIdNot(any(), any(), any());
	}

	// ---- E9: 종료 이벤트 ----

	@Test
	@DisplayName("AC-MG-E9 진행중 → 종료는 전이 성공 후 eventLogRepository.save 1회 → publishEvent(JourneyCompletedEvent(journeyId, 소유자)) 1회, 그 순서다")
	void completionSavesTheEventRowThenPublishesTheEvent() {
		Journey journey = spy(journey(USER_ID, JourneyStatus.IN_PROGRESS, 2));
		givenLoaded(journey);

		JourneySummaryResponseDto result = service.changeStatus(JOURNEY_ID, JourneyStatus.COMPLETED);

		assertThat(result.status()).isEqualTo(JourneyStatus.COMPLETED);
		InOrder order = inOrder(journey, eventLogRepository, eventPublisher);
		order.verify(journey).changeStatus(JourneyStatus.COMPLETED);
		order.verify(eventLogRepository, times(1)).save(any(EventLog.class));
		order.verify(eventPublisher, times(1)).publishEvent((Object) new JourneyCompletedEvent(JOURNEY_ID, USER_ID));
	}

	@Test
	@DisplayName("AC-MG-E9 저장되는 행은 journey_completed, user_id=소유자, session_id=Journey 의 세션, journey_id 이고 payload 의 완료/전체 항목 수가 2/3 이다")
	void savedRowCarriesColumnsAndItemCounts() {
		givenLoaded(journey(USER_ID, JourneyStatus.IN_PROGRESS, 2));

		service.changeStatus(JOURNEY_ID, JourneyStatus.COMPLETED);

		ArgumentCaptor<EventLog> saved = ArgumentCaptor.forClass(EventLog.class);
		verify(eventLogRepository, times(1)).save(saved.capture());
		EventLog row = saved.getValue();
		assertThat(row.getEventType()).isEqualTo("journey_completed");
		assertThat(row.getUserId()).isEqualTo(USER_ID);
		assertThat(row.getSessionId()).isEqualTo(SESSION_ID);
		assertThat(row.getJourneyId()).isEqualTo(JOURNEY_ID);
		JsonNode payload = ApiJson.parse(row.getPayload());
		assertThat(payload.get("journeyId").stringValue()).isEqualTo(JOURNEY_ID.toString());
		assertThat(payload.get("completedItemCount").intValue()).isEqualTo(2);
		assertThat(payload.get("totalItemCount").intValue()).isEqualTo(3);
	}

	@Test
	@DisplayName("AC-MG-E9 항목이 없는 Journey 는 0/0, 세션이 없는 Journey 는 session_id 가 null 이다")
	void emptyJourneyAndMissingSessionAreHandled() {
		Journey journey = OrchestrationFixtures.headerOnly(false, false);
		ReflectionTestUtils.setField(journey, "user", AppUser.createGuest(USER_ID));
		advanceTo(journey, JourneyStatus.IN_PROGRESS);
		givenLoaded(journey);

		service.changeStatus(JOURNEY_ID, JourneyStatus.COMPLETED);

		ArgumentCaptor<EventLog> saved = ArgumentCaptor.forClass(EventLog.class);
		verify(eventLogRepository, times(1)).save(saved.capture());
		assertThat(saved.getValue().getSessionId()).isNull();
		JsonNode payload = ApiJson.parse(saved.getValue().getPayload());
		assertThat(payload.get("completedItemCount").intValue()).isZero();
		assertThat(payload.get("totalItemCount").intValue()).isZero();
	}

	@Test
	@DisplayName("AC-MG-E9 완료 항목이 하나도 없어도 종료는 성공하고 0/3 으로 기록한다")
	void noCompletedItemsIsZeroOverTotal() {
		givenLoaded(journey(USER_ID, JourneyStatus.IN_PROGRESS, 0));

		service.changeStatus(JOURNEY_ID, JourneyStatus.COMPLETED);

		ArgumentCaptor<EventLog> saved = ArgumentCaptor.forClass(EventLog.class);
		verify(eventLogRepository).save(saved.capture());
		JsonNode payload = ApiJson.parse(saved.getValue().getPayload());
		assertThat(payload.get("completedItemCount").intValue()).isZero();
		assertThat(payload.get("totalItemCount").intValue()).isEqualTo(3);
	}
}
