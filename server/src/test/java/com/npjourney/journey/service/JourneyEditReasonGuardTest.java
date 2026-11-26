package com.npjourney.journey.service;

import static com.npjourney.journey.integration.EditFixtures.JOURNEY_ID;
import static com.npjourney.journey.integration.EditFixtures.OWNER_ID;
import static com.npjourney.journey.integration.EditFixtures.SESSION_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.entity.JourneyItem;
import com.npjourney.journey.integration.EditFixtures;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.record.entity.EventLog;
import com.npjourney.record.repository.EventLogRepository;
import com.npjourney.session.repository.SessionConditionRepository;
import com.npjourney.user.repository.AppUserRepository;
import com.npjourney.auth.support.ApiJson;
import java.lang.reflect.Method;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/**
 * Step E 가드와 편집 후 결과 저장(AC-ED-S5 단위, S10, S11, S14). JourneyService 는 Repository mock 으로 만든다.
 * Journey 는 값이 있는 엔티티(항목 id 101~105)이고, 어떤 조회 메서드를 쓰더라도 같은 엔티티를 돌려주게 스텁한다.
 */
@DisplayName("JourneyService 편집 이력 가드·편집 후 Step E 저장 (Spring 없음: Repository mock)")
class JourneyEditReasonGuardTest {

	private JourneyRepository journeyRepository;
	private EventLogRepository eventLogRepository;
	private CurrentUserProvider currentUserProvider;
	private JourneyService service;

	@BeforeEach
	void setUp() {
		journeyRepository = mock(JourneyRepository.class);
		eventLogRepository = mock(EventLogRepository.class);
		currentUserProvider = mock(CurrentUserProvider.class);
		service = new JourneyService(journeyRepository, mock(AppUserRepository.class),
				mock(SessionConditionRepository.class), currentUserProvider, eventLogRepository,
				mock(ApplicationEventPublisher.class));
	}

	/** reasonStatus·이유 유무를 지정한 Journey 를 어떤 조회로도 돌려주게 한다. */
	private Journey givenJourney(ReasonStatus status, boolean withReasons) {
		EditFixtures.ScenarioBuilder builder = EditFixtures.scenario().reasonStatus(status);
		if (!withReasons) {
			builder.withoutReasons();
		}
		Journey journey = builder.build().toEntity();
		given(journeyRepository.findWithItemsByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
		given(journeyRepository.findById(JOURNEY_ID)).willReturn(Optional.of(journey));
		given(journeyRepository.lockByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
		return journey;
	}

	private void givenNoJourney() {
		given(journeyRepository.findWithItemsByJourneyId(JOURNEY_ID)).willReturn(Optional.empty());
		given(journeyRepository.findById(JOURNEY_ID)).willReturn(Optional.empty());
		given(journeyRepository.lockByJourneyId(JOURNEY_ID)).willReturn(Optional.empty());
	}

	private static List<String> reasonsOf(Journey journey) {
		return journey.getItems().stream().map(JourneyItem::getRecommendReason).toList();
	}

	private EventLog singleSavedEventLog() {
		ArgumentCaptor<EventLog> captor = ArgumentCaptor.forClass(EventLog.class);
		verify(eventLogRepository, times(1)).save(captor.capture());
		return captor.getValue();
	}

	// ---- S11: updateReasons / failReasons 가드 ----

	@Test
	@DisplayName("AC-ED-S11 updateReasons: 편집 이력이 있으면 아무 항목도 바꾸지 않고 DONE 으로 바꾸지도 않는다")
	void updateReasonsIsSkippedWhenEditLogExists() {
		Journey journey = givenJourney(ReasonStatus.PENDING, false);
		given(journeyRepository.hasEditLog(JOURNEY_ID)).willReturn(true);

		service.updateReasons(JOURNEY_ID, Map.of(1, "엉뚱한-1", 2, "엉뚱한-2", 3, "엉뚱한-3"));

		assertThat(reasonsOf(journey)).containsOnlyNulls();
		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.PENDING);
		verifyNoInteractions(eventLogRepository);
	}

	@Test
	@DisplayName("AC-ED-S11 failReasons: 편집 이력이 있으면 상태를 바꾸지 않고 event_log 1행만 남긴다")
	void failReasonsOnlyRecordsEventWhenEditLogExists() {
		Journey journey = givenJourney(ReasonStatus.PENDING, false);
		given(journeyRepository.hasEditLog(JOURNEY_ID)).willReturn(true);

		service.failReasons(JOURNEY_ID, OWNER_ID, SESSION_ID, ReasonFailureCause.LLM_CALL_FAILED);

		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.PENDING);
		EventLog row = singleSavedEventLog();
		assertThat(row.getEventType()).isEqualTo("reason_generation_failed");
		assertThat(row.getJourneyId()).isEqualTo(JOURNEY_ID);
		assertThat(row.getUserId()).isEqualTo(OWNER_ID);
		assertThat(row.getSessionId()).isEqualTo(SESSION_ID);
		JsonNode payload = ApiJson.parse(row.getPayload());
		assertThat(ApiJson.keys(payload)).containsExactly("cause", "journeyId");
		assertThat(payload.get("cause").stringValue()).isEqualTo("LLM_CALL_FAILED");
	}

	@Test
	@DisplayName("AC-ED-S11 편집 이력이 없으면 기존 동작 그대로: updateReasons 는 seqNo 로 저장하고 DONE, failReasons 는 FAILED + event_log 1행")
	void behavesAsBeforeWhenNoEditLog() {
		Journey updated = givenJourney(ReasonStatus.PENDING, false);
		given(journeyRepository.hasEditLog(JOURNEY_ID)).willReturn(false);

		service.updateReasons(JOURNEY_ID, Map.of(1, "이유-1", 3, "이유-3"));

		assertThat(reasonsOf(updated)).containsExactly("이유-1", null, "이유-3", null, null);
		assertThat(updated.getReasonStatus()).isEqualTo(ReasonStatus.DONE);

		Journey failed = givenJourney(ReasonStatus.PENDING, false);
		service.failReasons(JOURNEY_ID, OWNER_ID, SESSION_ID, ReasonFailureCause.TIMEOUT);

		assertThat(failed.getReasonStatus()).isEqualTo(ReasonStatus.FAILED);
		singleSavedEventLog();
	}

	// ---- S10: failEditedReasons ----

	@Test
	@DisplayName("AC-ED-S10 failEditedReasons: PENDING 이면 FAILED 로 바꾸고 event_log(reason_generation_failed) 1행을 남긴다")
	void failEditedReasonsMarksPendingAsFailed() {
		Journey journey = givenJourney(ReasonStatus.PENDING, true);

		service.failEditedReasons(JOURNEY_ID, OWNER_ID, SESSION_ID, ReasonFailureCause.PORT_ERROR);

		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.FAILED);
		assertThat(reasonsOf(journey)).as("유지 항목의 이유는 그대로").doesNotContainNull();
		EventLog row = singleSavedEventLog();
		assertThat(row.getEventType()).isEqualTo("reason_generation_failed");
		assertThat(row.getJourneyId()).isEqualTo(JOURNEY_ID);
		assertThat(row.getUserId()).isEqualTo(OWNER_ID);
		assertThat(row.getSessionId()).isEqualTo(SESSION_ID);
		JsonNode payload = ApiJson.parse(row.getPayload());
		assertThat(ApiJson.keys(payload)).containsExactly("cause", "journeyId");
		assertThat(payload.get("journeyId").stringValue()).isEqualTo(JOURNEY_ID.toString());
		assertThat(payload.get("cause").stringValue()).isEqualTo("PORT_ERROR");
	}

	@Test
	@DisplayName("AC-ED-S10 이미 DONE 이면 failEditedReasons 는 상태를 바꾸지 않는다(event_log 행은 남긴다)")
	void failEditedReasonsKeepsDone() {
		Journey journey = givenJourney(ReasonStatus.DONE, true);

		service.failEditedReasons(JOURNEY_ID, OWNER_ID, SESSION_ID, ReasonFailureCause.TIMEOUT);

		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.DONE);
		singleSavedEventLog();
	}

	@Test
	@DisplayName("AC-ED-S10 Journey 가 없으면 failEditedReasons 는 예외 없이 돌아오고 행을 만들지 않는다")
	void failEditedReasonsIgnoresMissingJourney() {
		givenNoJourney();

		assertThatCode(() -> service.failEditedReasons(JOURNEY_ID, OWNER_ID, SESSION_ID, ReasonFailureCause.TIMEOUT))
				.doesNotThrowAnyException();

		verify(eventLogRepository, never()).save(any(EventLog.class));
	}

	@Test
	@DisplayName("AC-ED-S10 failEditedReasons 는 REQUIRES_NEW, applyEditedReasons 는 쓰기 @Transactional(REQUIRED)이다")
	void transactionAnnotations() throws NoSuchMethodException {
		Method fail = JourneyService.class.getMethod("failEditedReasons", java.util.UUID.class, String.class,
				String.class, ReasonFailureCause.class);
		Method apply = JourneyService.class.getMethod("applyEditedReasons", java.util.UUID.class, Map.class);

		Transactional failTx = fail.getAnnotation(Transactional.class);
		Transactional applyTx = apply.getAnnotation(Transactional.class);
		assertThat(failTx).isNotNull();
		assertThat(failTx.propagation()).isEqualTo(Propagation.REQUIRES_NEW);
		assertThat(failTx.readOnly()).isFalse();
		assertThat(applyTx).isNotNull();
		assertThat(applyTx.readOnly()).isFalse();
		assertThat(applyTx.propagation()).isEqualTo(Propagation.REQUIRED);
	}

	// ---- S5(단위): applyEditedReasons 는 itemId 키 ----

	@Test
	@DisplayName("AC-ED-S5 applyEditedReasons: Journey 에 있는 itemId 의 항목에만 이유를 쓰고 없는 id 는 무시하며 DONE 이 된다")
	void applyEditedReasonsWritesByItemId() {
		Journey journey = givenJourney(ReasonStatus.PENDING, false);
		given(journeyRepository.hasEditLog(JOURNEY_ID)).willReturn(true);

		service.applyEditedReasons(JOURNEY_ID, Map.of(102L, "이유-102", 104L, "이유-104", 999L, "삭제된 항목"));

		assertThat(reasonsOf(journey)).containsExactly(null, "이유-102", null, "이유-104", null);
		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.DONE);
	}

	@Test
	@DisplayName("AC-ED-S5 맵에 없는 항목의 기존 이유는 건드리지 않는다(재생성 대상만 저장)")
	void applyEditedReasonsKeepsOtherReasons() {
		Journey journey = givenJourney(ReasonStatus.PENDING, true);
		List<String> before = reasonsOf(journey);

		service.applyEditedReasons(JOURNEY_ID, Map.of(103L, "새 이유"));

		List<String> after = reasonsOf(journey);
		assertThat(after.get(2)).isEqualTo("새 이유");
		assertThat(after.subList(0, 2)).isEqualTo(before.subList(0, 2));
		assertThat(after.subList(3, 5)).isEqualTo(before.subList(3, 5));
	}

	@Test
	@DisplayName("AC-ED-S5 맵의 id 가 모두 사라진 항목이어도 오류 없이 DONE 이 되고 어떤 이유도 바뀌지 않는다")
	void applyEditedReasonsWithOnlyVanishedIds() {
		Journey journey = givenJourney(ReasonStatus.PENDING, true);
		List<String> before = reasonsOf(journey);

		service.applyEditedReasons(JOURNEY_ID, Map.of(777L, "사라진 항목", 888L, "사라진 항목"));

		assertThat(reasonsOf(journey)).isEqualTo(before);
		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.DONE);
	}

	@Test
	@DisplayName("AC-ED-S5 Journey 가 없으면 applyEditedReasons 는 예외 없이 돌아온다")
	void applyEditedReasonsIgnoresMissingJourney() {
		givenNoJourney();

		assertThatCode(() -> service.applyEditedReasons(JOURNEY_ID, Map.of(101L, "이유"))).doesNotThrowAnyException();
	}

	// ---- S14 ----

	@Test
	@DisplayName("AC-ED-S14 applyEditedReasons·failEditedReasons 는 CurrentUserProvider 를 호출하지 않는다(시스템 호출)")
	void systemCallsDoNotReadUserContext() {
		givenJourney(ReasonStatus.PENDING, false);

		service.applyEditedReasons(JOURNEY_ID, Map.of(101L, "이유"));
		service.failEditedReasons(JOURNEY_ID, OWNER_ID, SESSION_ID, ReasonFailureCause.TIMEOUT);

		verifyNoInteractions(currentUserProvider);
	}
}
