package com.npjourney.journey.service;

import static com.npjourney.auth.support.BusinessAssertions.assertBusiness;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.JOURNEY_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.SESSION_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.USER_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.storedJourney;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUser;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.dto.JourneyResponseDto;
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
import java.lang.reflect.Method;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/**
 * JRN-02~05 서비스와 Step E 시스템 호출(AC-JR-G, L3, S4·S6, W9, M7, A12·A13·A18 단위). Repository·협력자는 mock 이다.
 * 인가는 CurrentUserProvider mock 으로 재현한다: assertOwner 가 FORBIDDEN 을 던지게 stub 한다.
 */
@DisplayName("JourneyService 조회·상태·메모·Step E 반영 (Spring 없음: Repository·협력자 mock)")
class JourneyReadServiceTest {

	private static final String OTHER_USER_ID = "user-b";
	private static final OffsetDateTime FLUSHED_AT = OffsetDateTime.parse("2026-10-17T14:05:00+09:00");

	private JourneyRepository journeyRepository;
	private CurrentUserProvider currentUserProvider;
	private EventLogRepository eventLogRepository;
	private JourneyService service;

	@BeforeEach
	void setUp() {
		SecurityContextHolder.clearContext();
		journeyRepository = mock(JourneyRepository.class);
		currentUserProvider = mock(CurrentUserProvider.class);
		eventLogRepository = mock(EventLogRepository.class);
		service = new JourneyService(journeyRepository, mock(AppUserRepository.class),
				mock(SessionConditionRepository.class), currentUserProvider, eventLogRepository,
				mock(ApplicationEventPublisher.class));
		given(currentUserProvider.require()).willReturn(new CurrentUser(USER_ID, false));
	}

	// ---- 도우미 ----

	private static Journey ownedJourney(String ownerUserId) {
		Journey journey = storedJourney();
		AppUser owner = AppUser.createGuest(ownerUserId);
		journey.assignOwner(owner, SessionCondition.create(SESSION_ID, owner));
		return journey;
	}

	private static Journey journeyWithoutOwner() {
		return storedJourney();
	}

	private void givenLoaded(Journey journey) {
		given(journeyRepository.findWithItemsByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
	}

	private void givenForbidden(String ownerUserIdOrNull) {
		doThrow(new BusinessException(ErrorCode.FORBIDDEN)).when(currentUserProvider).assertOwner(ownerUserIdOrNull);
	}

	private static JourneySummaryResponseDto summary(String title, JourneyStatus status, int itemCount) {
		return new JourneySummaryResponseDto(UUID.randomUUID(), title, ParkName.NAEJANGSAN, status, OrchestrationFixtures.DATE, itemCount);
	}

	private static Method methodNamed(String name) {
		return Arrays.stream(JourneyService.class.getDeclaredMethods()).filter(m -> m.getName().equals(name))
				.findFirst().orElseThrow();
	}

	// ---- G: get ----

	@Test
	@DisplayName("AC-JR-G 서비스: 조회(findWithItems) → assertOwner(소유자 id) 순서이고 결과는 JourneyResponseDto.from 과 같다")
	void getLoadsChecksOwnerThenConverts() {
		Journey journey = ownedJourney(USER_ID);
		givenLoaded(journey);

		JourneyResponseDto result = service.get(JOURNEY_ID);

		InOrder order = inOrder(journeyRepository, currentUserProvider);
		order.verify(journeyRepository).findWithItemsByJourneyId(JOURNEY_ID);
		order.verify(currentUserProvider).assertOwner(USER_ID);
		assertThat(result).isEqualTo(JourneyResponseDto.from(journey));
		assertThat(result.items()).hasSize(3);
	}

	@Test
	@DisplayName("AC-JR-G·W3 서비스: 없는 Journey 는 404 JOURNEY_NOT_FOUND 이고 소유권 검사(assertOwner)는 하지 않는다")
	void getThrowsNotFoundBeforeOwnerCheck() {
		given(journeyRepository.findWithItemsByJourneyId(JOURNEY_ID)).willReturn(Optional.empty());

		assertBusiness(() -> service.get(JOURNEY_ID), ErrorCode.JOURNEY_NOT_FOUND);

		verify(currentUserProvider, never()).assertOwner(any());
	}

	@Test
	@DisplayName("AC-JR-G·W2 서비스: 남의 Journey 는 assertOwner 가 던진 403 FORBIDDEN 이 그대로 나간다")
	void getPropagatesForbidden() {
		givenLoaded(ownedJourney(OTHER_USER_ID));
		givenForbidden(OTHER_USER_ID);

		assertBusiness(() -> service.get(JOURNEY_ID), ErrorCode.FORBIDDEN);
	}

	@Test
	@DisplayName("AC-JR-G·W3 서비스: 소유자가 null 인 Journey 는 assertOwner(null) 을 호출하고 FORBIDDEN 이 나간다")
	void getPassesNullOwnerToAssertOwner() {
		givenLoaded(journeyWithoutOwner());
		givenForbidden(null);

		assertBusiness(() -> service.get(JOURNEY_ID), ErrorCode.FORBIDDEN);

		verify(currentUserProvider).assertOwner(null);
	}

	// ---- L3: listByUser ----

	@Test
	@DisplayName("AC-JR-L3 서비스: userId·status 가 없으면 토큰 사용자의 전체 요약 쿼리(findSummariesByUserId)를 쓴다")
	void listWithoutFiltersUsesTokenUser() {
		List<JourneySummaryResponseDto> rows = List.of(summary("A", JourneyStatus.PLANNING, 3));
		given(journeyRepository.findSummariesByUserId(USER_ID)).willReturn(rows);

		List<JourneySummaryResponseDto> result = service.listByUser(null, null);

		assertThat(result).isEqualTo(rows);
		verify(journeyRepository, never()).findSummariesByUserIdAndStatus(any(), any());
	}

	@Test
	@DisplayName("AC-JR-L2·L3 서비스: status 가 있으면 findSummariesByUserIdAndStatus(토큰 사용자, status) 를 쓴다")
	void listWithStatusUsesStatusQuery() {
		List<JourneySummaryResponseDto> rows = List.of(summary("B", JourneyStatus.IN_PROGRESS, 1));
		given(journeyRepository.findSummariesByUserIdAndStatus(USER_ID, JourneyStatus.IN_PROGRESS)).willReturn(rows);

		List<JourneySummaryResponseDto> result = service.listByUser(null, JourneyStatus.IN_PROGRESS);

		assertThat(result).isEqualTo(rows);
		verify(journeyRepository, never()).findSummariesByUserId(any());
	}

	@Test
	@DisplayName("AC-JR-L5 서비스: Journey 가 없으면 빈 목록(예외 없음)")
	void listReturnsEmptyList() {
		given(journeyRepository.findSummariesByUserId(USER_ID)).willReturn(List.of());

		assertThat(service.listByUser(null, null)).isEmpty();
	}

	@Test
	@DisplayName("AC-JR-L3 서비스: userId 가 토큰 사용자와 같으면 같은 결과를 돌려준다")
	void listWithSameUserIdReturnsOwnList() {
		List<JourneySummaryResponseDto> rows = List.of(summary("A", JourneyStatus.PLANNING, 3));
		given(journeyRepository.findSummariesByUserId(USER_ID)).willReturn(rows);

		assertThat(service.listByUser(USER_ID, null)).isEqualTo(rows);
	}

	@Test
	@DisplayName("AC-JR-L3 서비스: userId 가 다르면 assertOwner(요청 userId) 를 호출하고 403 이며 쿼리하지 않는다")
	void listWithOtherUserIdIsForbidden() {
		givenForbidden(OTHER_USER_ID);

		assertBusiness(() -> service.listByUser(OTHER_USER_ID, null), ErrorCode.FORBIDDEN);

		verify(currentUserProvider).assertOwner(OTHER_USER_ID);
		verify(journeyRepository, never()).findSummariesByUserId(any());
		verify(journeyRepository, never()).findSummariesByUserIdAndStatus(any(), any());
	}

	@ParameterizedTest(name = "[{index}] userId=\"{0}\"")
	@ValueSource(strings = {"", " ", "   ", "\t"})
	@DisplayName("AC-JR-L3 서비스: userId 가 공백이면 400 INVALID_REQUEST 이고 소유권 검사·쿼리 전에 끝난다")
	void listWithBlankUserIdIsBadRequest(String blank) {
		assertBusiness(() -> service.listByUser(blank, null), ErrorCode.INVALID_REQUEST);

		verify(currentUserProvider, never()).assertOwner(any());
		verify(journeyRepository, never()).findSummariesByUserId(any());
		verify(journeyRepository, never()).findSummariesByUserIdAndStatus(any(), any());
	}

	// ---- S: changeStatus ----

	@Test
	@DisplayName("AC-JR-S1·S6 서비스: 허용 전이는 조회 → assertOwner → changeStatus 순서이고 save 없이 엔티티 상태만 바뀐다")
	void changeStatusUsesDirtyChecking() {
		Journey journey = spy(ownedJourney(USER_ID));
		givenLoaded(journey);

		JourneySummaryResponseDto result = service.changeStatus(JOURNEY_ID, JourneyStatus.IN_PROGRESS);

		InOrder order = inOrder(journeyRepository, currentUserProvider, journey);
		order.verify(journeyRepository).findWithItemsByJourneyId(JOURNEY_ID);
		order.verify(currentUserProvider).assertOwner(USER_ID);
		order.verify(journey).changeStatus(JourneyStatus.IN_PROGRESS);
		assertThat(journey.getStatus()).isEqualTo(JourneyStatus.IN_PROGRESS);
		verify(journeyRepository, never()).save(any());
		verify(journeyRepository, never()).saveAndFlush(any());
		assertThat(result.journeyId()).isEqualTo(JOURNEY_ID);
		assertThat(result.title()).isEqualTo("내장산 국립공원 당일여행");
		assertThat(result.region()).isEqualTo(journey.getRegion());
		assertThat(result.status()).isEqualTo(JourneyStatus.IN_PROGRESS);
		assertThat(result.startDate()).isEqualTo(OrchestrationFixtures.DATE);
	}

	@Test
	@DisplayName("AC-JR-S6 서비스: itemCount 는 items.size() 와 같다(3개 → 3, 항목 없음 → 0)")
	void changeStatusReportsItemCount() {
		Journey withItems = ownedJourney(USER_ID);
		givenLoaded(withItems);
		assertThat(service.changeStatus(JOURNEY_ID, JourneyStatus.IN_PROGRESS).itemCount())
				.isEqualTo(withItems.getItems().size()).isEqualTo(3);

		Journey withoutItems = OrchestrationFixtures.headerOnly(false, false);
		AppUser owner = AppUser.createGuest(USER_ID);
		withoutItems.assignOwner(owner, SessionCondition.create(SESSION_ID, owner));
		givenLoaded(withoutItems);
		assertThat(service.changeStatus(JOURNEY_ID, JourneyStatus.IN_PROGRESS).itemCount()).isZero();
	}

	@Test
	@DisplayName("AC-JR-S2 서비스: 위반 전이(건너뛰기)는 409 INVALID_STATUS_TRANSITION 이고 상태는 불변, save 도 없다")
	void changeStatusRejectsInvalidTransition() {
		Journey journey = ownedJourney(USER_ID);
		givenLoaded(journey);

		assertBusiness(() -> service.changeStatus(JOURNEY_ID, JourneyStatus.COMPLETED),
				ErrorCode.INVALID_STATUS_TRANSITION);

		assertThat(journey.getStatus()).isEqualTo(JourneyStatus.PLANNING);
		verify(journeyRepository, never()).save(any());
	}

	@Test
	@DisplayName("AC-JR-S4 서비스: 남의 Journey 에 위반 전이를 요청해도 409 가 아니라 403 이다(상태 불변)")
	void changeStatusChecksOwnerBeforeTransition() {
		Journey journey = ownedJourney(OTHER_USER_ID);
		givenLoaded(journey);
		givenForbidden(OTHER_USER_ID);

		assertBusiness(() -> service.changeStatus(JOURNEY_ID, JourneyStatus.COMPLETED), ErrorCode.FORBIDDEN);

		assertThat(journey.getStatus()).isEqualTo(JourneyStatus.PLANNING);
	}

	@Test
	@DisplayName("AC-JR-S4 서비스: 없는 Journey 는 404 이고 assertOwner 는 호출하지 않는다")
	void changeStatusNotFound() {
		given(journeyRepository.findWithItemsByJourneyId(JOURNEY_ID)).willReturn(Optional.empty());

		assertBusiness(() -> service.changeStatus(JOURNEY_ID, JourneyStatus.IN_PROGRESS), ErrorCode.JOURNEY_NOT_FOUND);

		verify(currentUserProvider, never()).assertOwner(any());
	}

	// ---- W9: 인가 순서 ----

	@Test
	@DisplayName("AC-JR-W9 서비스: assertOwner 가 403 이면 changeStatus 는 엔티티를 변경하지 않는다(허용 전이여도)")
	void changeStatusDoesNotMutateWhenForbidden() {
		Journey journey = spy(ownedJourney(OTHER_USER_ID));
		givenLoaded(journey);
		givenForbidden(OTHER_USER_ID);

		assertBusiness(() -> service.changeStatus(JOURNEY_ID, JourneyStatus.IN_PROGRESS), ErrorCode.FORBIDDEN);

		verify(journey, never()).changeStatus(any());
		assertThat(journey.getStatus()).isEqualTo(JourneyStatus.PLANNING);
	}

	@Test
	@DisplayName("AC-JR-W9 서비스: assertOwner 가 403 이면 updateMemo 는 엔티티를 변경하지 않고 flush 도 하지 않는다")
	void updateMemoDoesNotMutateWhenForbidden() {
		Journey journey = spy(ownedJourney(OTHER_USER_ID));
		givenLoaded(journey);
		givenForbidden(OTHER_USER_ID);

		assertBusiness(() -> service.updateMemo(JOURNEY_ID, "남의 메모"), ErrorCode.FORBIDDEN);

		verify(journey, never()).updateMemo(any());
		assertThat(journey.getMemo()).isNull();
		verify(journeyRepository, never()).flush();
	}

	@Test
	@DisplayName("AC-JR-W9 서비스: 소유자 null 이면 changeStatus·updateMemo 모두 assertOwner(null) 을 거쳐 FORBIDDEN, 엔티티 불변")
	void mutationsWithNullOwnerAreForbidden() {
		Journey journey = journeyWithoutOwner();
		givenLoaded(journey);
		givenForbidden(null);

		assertBusiness(() -> service.changeStatus(JOURNEY_ID, JourneyStatus.IN_PROGRESS), ErrorCode.FORBIDDEN);
		assertBusiness(() -> service.updateMemo(JOURNEY_ID, "메모"), ErrorCode.FORBIDDEN);

		assertThat(journey.getStatus()).isEqualTo(JourneyStatus.PLANNING);
		assertThat(journey.getMemo()).isNull();
	}

	// ---- M7: updateMemo ----

	@Test
	@DisplayName("AC-JR-M7 서비스: updateMemo 는 journey.updateMemo → flush() → 변환 순서이고 응답은 flush 이후의 updatedAt 을 담는다")
	void updateMemoFlushesBeforeConverting() {
		Journey journey = spy(ownedJourney(USER_ID));
		givenLoaded(journey);
		doAnswer(invocation -> {
			ReflectionTestUtils.setField(journey, "updatedAt", FLUSHED_AT);
			return null;
		}).when(journeyRepository).flush();

		JourneyResponseDto result = service.updateMemo(JOURNEY_ID, "오늘 단풍이 좋았다");

		InOrder order = inOrder(journeyRepository, currentUserProvider, journey);
		order.verify(journeyRepository).findWithItemsByJourneyId(JOURNEY_ID);
		order.verify(currentUserProvider).assertOwner(USER_ID);
		order.verify(journey).updateMemo("오늘 단풍이 좋았다");
		order.verify(journeyRepository).flush();
		assertThat(result.memo()).isEqualTo("오늘 단풍이 좋았다");
		assertThat(result.updatedAt().toInstant()).isEqualTo(FLUSHED_AT.toInstant());
		assertThat(result).isEqualTo(JourneyResponseDto.from(journey));
		verify(journeyRepository, never()).save(any());
	}

	@Test
	@DisplayName("AC-JR-M3 서비스: memo 가 null 이면 메모를 지운다(updateMemo(null) → 응답 memo=null)")
	void updateMemoClearsWithNull() {
		Journey journey = ownedJourney(USER_ID);
		journey.updateMemo("기존 메모");
		givenLoaded(journey);

		JourneyResponseDto result = service.updateMemo(JOURNEY_ID, null);

		assertThat(journey.getMemo()).isNull();
		assertThat(result.memo()).isNull();
	}

	@Test
	@DisplayName("AC-JR-M3 서비스: 빈 문자열·공백은 트리밍 없이 그대로 저장한다")
	void updateMemoKeepsBlankValues() {
		Journey journey = ownedJourney(USER_ID);
		givenLoaded(journey);

		assertThat(service.updateMemo(JOURNEY_ID, "").memo()).isEmpty();
		assertThat(service.updateMemo(JOURNEY_ID, "  줄 \n 바꿈 ").memo()).isEqualTo("  줄 \n 바꿈 ");
	}

	@Test
	@DisplayName("AC-JR-W3 서비스: updateMemo 의 없는 Journey 는 404")
	void updateMemoNotFound() {
		given(journeyRepository.findWithItemsByJourneyId(JOURNEY_ID)).willReturn(Optional.empty());

		assertBusiness(() -> service.updateMemo(JOURNEY_ID, "메모"), ErrorCode.JOURNEY_NOT_FOUND);

		verify(journeyRepository, never()).flush();
	}

	// ---- A13: updateReasons ----

	@Test
	@DisplayName("AC-JR-A13(a) 맵에 있는 seqNo 만 갱신하고 없는 항목은 이미 있던 이유를 보존한다")
	void updateReasonsTouchesOnlyMappedItems() {
		Journey journey = ownedJourney(USER_ID);
		journey.getItems().get(1).updateReason("기존 이유");
		givenLoaded(journey);

		service.updateReasons(JOURNEY_ID, Map.of(1, "새 이유-1", 3, "새 이유-3"));

		assertThat(journey.getItems().get(0).getRecommendReason()).isEqualTo("새 이유-1");
		assertThat(journey.getItems().get(1).getRecommendReason()).isEqualTo("기존 이유");
		assertThat(journey.getItems().get(2).getRecommendReason()).isEqualTo("새 이유-3");
	}

	@Test
	@DisplayName("AC-JR-A13(b) 맵에만 있는 미지 seqNo(99)는 무시하고 예외를 던지지 않는다")
	void updateReasonsIgnoresUnknownSeqNo() {
		Journey journey = ownedJourney(USER_ID);
		givenLoaded(journey);

		assertThatCode(() -> service.updateReasons(JOURNEY_ID, Map.of(1, "이유-1", 99, "미지")))
				.doesNotThrowAnyException();

		assertThat(journey.getItems()).extracting(item -> item.getRecommendReason()).containsExactly("이유-1", null,
				null);
	}

	@Test
	@DisplayName("AC-JR-A13(c) 호출 후 reasonStatus 는 DONE 이다(일부 슬롯만 있어도)")
	void updateReasonsMarksDone() {
		Journey journey = ownedJourney(USER_ID);
		givenLoaded(journey);
		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.PENDING);

		service.updateReasons(JOURNEY_ID, Map.of(2, "이유-2"));

		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.DONE);
	}

	@Test
	@DisplayName("AC-JR-A13(d) Journey 가 없으면 예외 없이 반환하고 event_log 도 쓰지 않는다")
	void updateReasonsReturnsQuietlyWhenJourneyMissing() {
		given(journeyRepository.findWithItemsByJourneyId(JOURNEY_ID)).willReturn(Optional.empty());

		assertThatCode(() -> service.updateReasons(JOURNEY_ID, Map.of(1, "이유"))).doesNotThrowAnyException();

		verifyNoInteractions(eventLogRepository);
	}

	@Test
	@DisplayName("AC-JR-A12 서비스: updateReasons 는 SecurityContext 가 비어 있어도 CurrentUserProvider 를 호출하지 않는다")
	void updateReasonsDoesNotUseCurrentUser() {
		Journey journey = ownedJourney(USER_ID);
		givenLoaded(journey);
		assertThat(SecurityContextHolder.getContext().getAuthentication()).isNull();

		service.updateReasons(JOURNEY_ID, Map.of(1, "이유-1"));

		verify(currentUserProvider, never()).require();
		verify(currentUserProvider, never()).assertOwner(any());
	}

	// ---- A18: failReasons ----

	@Test
	@DisplayName("AC-JR-A18 failReasons: reasonStatus=FAILED 이고 event_log 1건(타입·user/session/journey 컬럼·payload 2키)을 저장한다")
	void failReasonsMarksFailedAndWritesOneEventLog() {
		Journey journey = ownedJourney(USER_ID);
		given(journeyRepository.findById(JOURNEY_ID)).willReturn(Optional.of(journey));

		service.failReasons(JOURNEY_ID, USER_ID, SESSION_ID, ReasonFailureCause.TIMEOUT);

		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.FAILED);
		ArgumentCaptor<EventLog> captor = ArgumentCaptor.forClass(EventLog.class);
		verify(eventLogRepository).save(captor.capture());
		EventLog logged = captor.getValue();
		assertThat(logged.getEventType()).isEqualTo("reason_generation_failed");
		assertThat(logged.getUserId()).isEqualTo(USER_ID);
		assertThat(logged.getSessionId()).isEqualTo(SESSION_ID);
		assertThat(logged.getJourneyId()).isEqualTo(JOURNEY_ID);
		JsonNode payload = ApiJson.parse(logged.getPayload());
		assertThat(ApiJson.keys(payload)).isEqualTo(new TreeSet<>(List.of("journeyId", "cause")));
		assertThat(payload.get("journeyId").stringValue()).isEqualTo(JOURNEY_ID.toString());
		assertThat(payload.get("cause").stringValue()).isEqualTo("TIMEOUT");
	}

	@Test
	@DisplayName("AC-JR-A18 failReasons: 추천 이유 컬럼은 건드리지 않는다(원래 값 유지)")
	void failReasonsKeepsRecommendReasons() {
		Journey journey = ownedJourney(USER_ID);
		journey.getItems().get(0).updateReason("기존 이유");
		given(journeyRepository.findById(JOURNEY_ID)).willReturn(Optional.of(journey));

		service.failReasons(JOURNEY_ID, USER_ID, SESSION_ID, ReasonFailureCause.PORT_ERROR);

		assertThat(journey.getItems()).extracting(item -> item.getRecommendReason()).containsExactly("기존 이유", null,
				null);
	}

	@Test
	@DisplayName("AC-JR-A18 failReasons: Journey 가 없으면 예외 없이 반환하고 event_log 도 만들지 않는다(FK)")
	void failReasonsWritesNothingWhenJourneyMissing() {
		given(journeyRepository.findById(JOURNEY_ID)).willReturn(Optional.empty());

		assertThatCode(() -> service.failReasons(JOURNEY_ID, USER_ID, SESSION_ID, ReasonFailureCause.EXECUTOR_REJECTED))
				.doesNotThrowAnyException();

		verifyNoInteractions(eventLogRepository);
	}

	@Test
	@DisplayName("AC-JR-A12 서비스: failReasons 도 CurrentUserProvider 를 호출하지 않는다")
	void failReasonsDoesNotUseCurrentUser() {
		given(journeyRepository.findById(JOURNEY_ID)).willReturn(Optional.of(ownedJourney(USER_ID)));

		service.failReasons(JOURNEY_ID, USER_ID, SESSION_ID, ReasonFailureCause.SAVE_FAILED);

		verify(currentUserProvider, never()).require();
		verify(currentUserProvider, never()).assertOwner(any());
	}

	@Test
	@DisplayName("AC-JR-A18 failReasons 는 @Transactional(propagation = REQUIRES_NEW, 쓰기)다(리플렉션)")
	void failReasonsRequiresNewTransaction() {
		Transactional transactional = methodNamed("failReasons").getAnnotation(Transactional.class);

		assertThat(transactional).isNotNull();
		assertThat(transactional.propagation()).isEqualTo(Propagation.REQUIRES_NEW);
		assertThat(transactional.readOnly()).isFalse();
	}

	// ---- ReasonGenerationEvents (A18 payload 계약) ----

	@Test
	@DisplayName("AC-JR-A18 이벤트 타입 상수는 reason_generation_failed 다")
	void eventTypeConstant() {
		assertThat(ReasonGenerationEvents.EVENT_TYPE).isEqualTo("reason_generation_failed");
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(ReasonFailureCause.class)
	@DisplayName("AC-JR-A18 ReasonGenerationEvents.failed: 컬럼은 인자 그대로, payload 는 정확히 {journeyId, cause=ENUM 이름} 2키이며 식별 값이 없다")
	void buildsFailedEventForEveryCause(ReasonFailureCause cause) {
		EventLog event = ReasonGenerationEvents.failed(USER_ID, SESSION_ID, JOURNEY_ID, cause);

		assertThat(event.getEventType()).isEqualTo("reason_generation_failed");
		assertThat(event.getUserId()).isEqualTo(USER_ID);
		assertThat(event.getSessionId()).isEqualTo(SESSION_ID);
		assertThat(event.getJourneyId()).isEqualTo(JOURNEY_ID);
		JsonNode payload = ApiJson.parse(event.getPayload());
		assertThat(ApiJson.keys(payload)).isEqualTo(new TreeSet<>(List.of("journeyId", "cause")));
		assertThat(payload.get("journeyId").stringValue()).isEqualTo(JOURNEY_ID.toString());
		assertThat(payload.get("cause").stringValue()).isEqualTo(cause.name());
		assertThat(event.getPayload()).doesNotContain(USER_ID).doesNotContain(SESSION_ID);
	}
}
