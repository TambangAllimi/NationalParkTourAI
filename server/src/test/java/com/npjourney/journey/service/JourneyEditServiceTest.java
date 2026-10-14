package com.npjourney.journey.service;

import static com.npjourney.journey.integration.EditFixtures.JOURNEY_ID;
import static com.npjourney.journey.integration.EditFixtures.OWNER_ID;
import static com.npjourney.journey.integration.EditFixtures.SESSION_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.atLeastOnce;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.spy;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.EditType;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUser;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.dto.EditCommit;
import com.npjourney.journey.dto.EditCommitItem;
import com.npjourney.journey.dto.JourneyEditBase;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.entity.JourneyEditLog;
import com.npjourney.journey.entity.JourneyItem;
import com.npjourney.journey.integration.EditFixtures;
import com.npjourney.journey.integration.EditFixtures.EditScenario;
import com.npjourney.journey.integration.EditFixtures.Row;
import com.npjourney.journey.integration.EditFixtures.Spot;
import com.npjourney.journey.repository.JourneyEditLogRepository;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.record.entity.EventLog;
import com.npjourney.record.repository.EventLogRepository;
import java.lang.reflect.Method;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/**
 * JourneyEditService(AC-ED-A2·A3·A6·A7·A9·A12, M1~M5·M8, S1~S3 의 대상 계산, P5·D5 의 트랜잭션 경계).
 * Repository·이벤트 발행기는 Mockito mock 이다. IDENTITY 가 주는 새 행의 id 는 flush 호출 시 이 테스트가 부여한다.
 */
@DisplayName("JourneyEditService (Spring 없음: Repository mock)")
class JourneyEditServiceTest {

	private static final String CONFLICT_MESSAGE = "다른 요청으로 일정이 먼저 변경되었습니다. 새로 불러온 뒤 다시 시도해 주세요.";
	private static final String CLOSED_MESSAGE = "종료된 여행은 수정할 수 없습니다.";
	private static final long LOG_ID = 77L;
	private static final long FIRST_NEW_ITEM_ID = 1_000L;

	private JourneyRepository journeyRepository;
	private JourneyEditLogRepository journeyEditLogRepository;
	private EventLogRepository eventLogRepository;
	private ApplicationEventPublisher eventPublisher;
	private CurrentUserProvider currentUserProvider;
	private JourneyEditService service;
	private final AtomicLong nextItemId = new AtomicLong(FIRST_NEW_ITEM_ID);

	/** 현재 사용자를 고정하는 CurrentUserProvider(소유자와 다르면 FORBIDDEN, null 소유자도 FORBIDDEN). */
	private static class FixedUser implements CurrentUserProvider {

		private final String userId;

		FixedUser(String userId) {
			this.userId = userId;
		}

		@Override
		public CurrentUser require() {
			return new CurrentUser(userId, false);
		}

		@Override
		public void assertOwner(String ownerUserId) {
			if (!userId.equals(ownerUserId)) {
				throw new BusinessException(ErrorCode.FORBIDDEN);
			}
		}
	}

	@BeforeEach
	void setUp() {
		journeyRepository = mock(JourneyRepository.class);
		journeyEditLogRepository = mock(JourneyEditLogRepository.class);
		eventLogRepository = mock(EventLogRepository.class);
		eventPublisher = mock(ApplicationEventPublisher.class);
		currentUserProvider = spy(new FixedUser(OWNER_ID));
		service = new JourneyEditService(journeyRepository, journeyEditLogRepository, eventLogRepository,
				eventPublisher, currentUserProvider);
		given(journeyEditLogRepository.save(any(JourneyEditLog.class))).willAnswer(invocation -> {
			JourneyEditLog saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "logId", LOG_ID);
			return saved;
		});
	}

	// ---- 도우미 ----

	/** 어떤 조회·잠금 메서드로 읽어도 같은 엔티티를 돌려주고, flush 때 새 행에 id 를 부여한다. */
	private Journey givenJourney(Journey journey) {
		given(journeyRepository.findWithItemsByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
		given(journeyRepository.findById(JOURNEY_ID)).willReturn(Optional.of(journey));
		given(journeyRepository.lockByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
		doAnswer(invocation -> {
			assignIds(journey);
			return null;
		}).when(journeyRepository).flush();
		given(journeyRepository.saveAndFlush(any(Journey.class))).willAnswer(invocation -> {
			assignIds(invocation.getArgument(0));
			return invocation.getArgument(0);
		});
		given(journeyRepository.save(any(Journey.class))).willAnswer(invocation -> {
			assignIds(invocation.getArgument(0));
			return invocation.getArgument(0);
		});
		return journey;
	}

	private Journey givenJourney(EditScenario scenario) {
		return givenJourney(scenario.toEntity());
	}

	private void assignIds(Journey journey) {
		for (JourneyItem item : journey.getItems()) {
			if (item.getItemId() == null) {
				ReflectionTestUtils.setField(item, "itemId", nextItemId.getAndIncrement());
			}
		}
	}

	private static JourneyEditBase baseOf(Journey journey) {
		String sessionId = journey.getSession() == null ? null : journey.getSession().getSessionId();
		return new JourneyEditBase(JourneyResponseDto.from(journey), sessionId);
	}

	/**
	 * 결과 시나리오(result)의 각 줄을 EditCommit 으로 옮긴다. keptIds[i] 가 null 이면 새 행이다.
	 * 시각·이동은 result 의 값이고 헤더는 result 의 출발·귀가 값이다.
	 */
	private static EditCommit commitOf(JourneyEditBase base, EditScenario result, List<Long> keptIds,
			List<AddedVia> addedVias, EditType editType, int firstChanged, List<Long> removedByRemoveOp) {
		List<EditCommitItem> items = new ArrayList<>();
		for (Row row : result.rows()) {
			Spot spot = row.spot();
			int index = row.seqNo() - 1;
			items.add(new EditCommitItem(keptIds.get(index), spot.placeType(), spot.placeRefId(), spot.name(),
					spot.category(), spot.point().lat(), spot.point().lng(), spot.source(), null,
					addedVias.get(index), row.arrival(), row.departure(), row.stayMin(), row.travelToNextMin(),
					row.travelEstimated()));
		}
		return new EditCommit(base.fingerprint(), editType, items, result.originTravelMin(),
				result.originTravelEstimated(), result.returnTravelMin(), result.returnTravelEstimated(),
				firstChanged, removedByRemoveOp);
	}

	private static List<Long> ids(Long... values) {
		return Arrays.asList(values);
	}

	private static List<AddedVia> initial(int count) {
		return java.util.Collections.nCopies(count, AddedVia.INITIAL);
	}

	/** REMOVE 3번(itemId 103) 의 커밋. */
	private static EditCommit removeThirdCommit(JourneyEditBase base) {
		return commitOf(base, EditFixtures.scenario().spots(1, 2, 4, 5).build(), ids(101L, 102L, 104L, 105L),
				initial(4), EditType.MANUAL_EDIT, 2, ids(103L));
	}

	/** 메모리 목록의 순서(변경 순)에 기대지 않도록 seqNo 순으로 본다. */
	private static List<JourneyItem> sorted(Journey journey) {
		return journey.getItems().stream().sorted(Comparator.comparingInt(JourneyItem::getSeqNo)).toList();
	}

	private static List<String> reasonsOf(Journey journey) {
		return sorted(journey).stream().map(JourneyItem::getRecommendReason).toList();
	}

	private static List<Long> idsOf(Journey journey) {
		return sorted(journey).stream().map(JourneyItem::getItemId).toList();
	}

	private static List<Integer> seqNosOf(Journey journey) {
		return sorted(journey).stream().map(JourneyItem::getSeqNo).toList();
	}

	private static void assertBusiness(Runnable action, ErrorCode code, String messageOrNull) {
		assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class, error -> {
			assertThat(error.errorCode()).isEqualTo(code);
			if (messageOrNull != null) {
				assertThat(error.getMessage()).isEqualTo(messageOrNull);
			}
		});
	}

	private void assertNothingWritten() {
		verify(journeyEditLogRepository, never()).save(any(JourneyEditLog.class));
		verifyNoInteractions(eventLogRepository, eventPublisher);
	}

	// ---- 읽기 단계: 404 → 403 → 409 ----

	@Test
	@DisplayName("loadEditable: 본인 Journey 면 응답 DTO 와 세션 id 를 담은 JourneyEditBase 를 돌려준다")
	void loadEditableReturnsBase() {
		Journey journey = givenJourney(EditFixtures.scenario().build());

		JourneyEditBase base = service.loadEditable(JOURNEY_ID);

		assertThat(base.journey()).isEqualTo(JourneyResponseDto.from(journey));
		assertThat(base.sessionId()).isEqualTo(SESSION_ID);
		assertThat(base.fingerprint()).isNotBlank();
	}

	@Test
	@DisplayName("loadEditable: 세션이 없는 Journey 의 sessionId 는 null 이다(AC-ED-R13)")
	void loadEditableWithoutSession() {
		givenJourney(EditFixtures.scenario().session(null).build());

		assertThat(service.loadEditable(JOURNEY_ID).sessionId()).isNull();
	}

	@Test
	@DisplayName("AC-ED-A7 loadEditable: COMPLETED 이면 409 INVALID_STATUS_TRANSITION '종료된 여행은 수정할 수 없습니다.'")
	void loadEditableRejectsCompletedJourney() {
		givenJourney(EditFixtures.scenario().status(JourneyStatus.COMPLETED).build());

		assertBusiness(() -> service.loadEditable(JOURNEY_ID), ErrorCode.INVALID_STATUS_TRANSITION, CLOSED_MESSAGE);
	}

	@Test
	@DisplayName("AC-ED-A7 loadEditable: PLANNING·IN_PROGRESS 는 허용된다")
	void loadEditableAllowsPlanningAndInProgress() {
		givenJourney(EditFixtures.scenario().status(JourneyStatus.PLANNING).build());
		assertThat(service.loadEditable(JOURNEY_ID).journey().status()).isEqualTo(JourneyStatus.PLANNING);

		givenJourney(EditFixtures.scenario().status(JourneyStatus.IN_PROGRESS).build());
		assertThat(service.loadEditable(JOURNEY_ID).journey().status()).isEqualTo(JourneyStatus.IN_PROGRESS);
	}

	@Test
	@DisplayName("loadEditable·loadReadable: 없는 Journey 는 404 JOURNEY_NOT_FOUND 다")
	void loadMissingJourneyIsNotFound() {
		given(journeyRepository.findWithItemsByJourneyId(JOURNEY_ID)).willReturn(Optional.empty());
		given(journeyRepository.findById(JOURNEY_ID)).willReturn(Optional.empty());

		assertBusiness(() -> service.loadEditable(JOURNEY_ID), ErrorCode.JOURNEY_NOT_FOUND, null);
		assertBusiness(() -> service.loadReadable(JOURNEY_ID), ErrorCode.JOURNEY_NOT_FOUND, null);
	}

	@Test
	@DisplayName("AC-ED-A9 loadEditable·loadReadable: 남의 Journey·소유자 NULL 은 403 FORBIDDEN 이고 종료 여부(409)보다 먼저다")
	void loadChecksOwnershipBeforeStatus() {
		givenJourney(EditFixtures.scenario().owner("someone-else").status(JourneyStatus.COMPLETED).build());
		assertBusiness(() -> service.loadEditable(JOURNEY_ID), ErrorCode.FORBIDDEN, null);
		assertBusiness(() -> service.loadReadable(JOURNEY_ID), ErrorCode.FORBIDDEN, null);

		givenJourney(EditFixtures.scenario().owner(null).build());
		assertBusiness(() -> service.loadEditable(JOURNEY_ID), ErrorCode.FORBIDDEN, null);
		assertBusiness(() -> service.loadReadable(JOURNEY_ID), ErrorCode.FORBIDDEN, null);
	}

	@Test
	@DisplayName("AC-ED-K7 loadReadable: COMPLETED 여도 읽을 수 있다(대체 후보는 종료된 Journey 에서도 200)")
	void loadReadableAllowsCompletedJourney() {
		givenJourney(EditFixtures.scenario().status(JourneyStatus.COMPLETED).build());

		JourneyEditBase base = service.loadReadable(JOURNEY_ID);

		assertThat(base.journey().status()).isEqualTo(JourneyStatus.COMPLETED);
	}

	// ---- commit: 정상 ----

	@Test
	@DisplayName("AC-ED-A1 commit(REMOVE 3번): 응답 items 의 seqNo 가 1..4 연속이고 엔티티·응답 시각이 커밋 값과 같으며 이유는 보존된다")
	void commitRemoveRewritesItemsAndKeepsReasons() {
		EditScenario original = EditFixtures.scenario().build();
		Journey journey = givenJourney(original);
		EditScenario result = EditFixtures.scenario().spots(1, 2, 4, 5).build();
		EditCommit commit = removeThirdCommit(baseOf(journey));

		JourneyResponseDto response = service.commit(JOURNEY_ID, commit);

		assertThat(idsOf(journey)).containsExactly(101L, 102L, 104L, 105L);
		assertThat(seqNosOf(journey)).containsExactly(1, 2, 3, 4);
		assertThat(reasonsOf(journey)).containsExactly(original.row(1).reason(), original.row(2).reason(),
				original.row(4).reason(), original.row(5).reason());
		assertThat(response.items()).extracting(JourneyItemResponseDto::seqNo).containsExactly(1, 2, 3, 4);
		assertThat(response.items()).extracting(JourneyItemResponseDto::itemId).containsExactly(101L, 102L, 104L, 105L);
		for (int index = 0; index < 4; index++) {
			Row expected = result.row(index + 1);
			JourneyItemResponseDto item = response.items().get(index);
			assertThat(item.arrivalTime().toInstant()).isEqualTo(expected.arrival().toInstant());
			assertThat(item.departureTime().toInstant()).isEqualTo(expected.departure().toInstant());
			assertThat(item.durationMin()).isEqualTo(expected.stayMin());
			assertThat(item.travelTimeToNextMin()).isEqualTo(expected.travelToNextMin());
			assertThat(item.travelEstimated()).isEqualTo(expected.travelEstimated());
		}
		assertThat(response.timing().returnArrivalTime().toInstant()).isEqualTo(result.returnArrival().toInstant());
		assertThat(response.timing().returnTravelMin()).isEqualTo(result.returnTravelMin());
		assertThat(response.reasonStatus()).as("REMOVE 만이고 편집 전 DONE 이면 PENDING 으로 돌아가지 않는다")
				.isEqualTo(ReasonStatus.DONE);
	}

	@Test
	@DisplayName("AC-ED-A8 commit: 제목·상태·메모·출발 시각·출발지·권역·교통수단은 바뀌지 않는다")
	void commitKeepsUntouchedHeaderFields() {
		Journey journey = givenJourney(EditFixtures.scenario().status(JourneyStatus.IN_PROGRESS).build());
		journey.updateMemo("기억할 메모");
		JourneyResponseDto before = JourneyResponseDto.from(journey);

		JourneyResponseDto after = service.commit(JOURNEY_ID, removeThirdCommit(baseOf(journey)));

		assertThat(after.title()).isEqualTo(before.title());
		assertThat(after.status()).isEqualTo(JourneyStatus.IN_PROGRESS);
		assertThat(after.memo()).isEqualTo("기억할 메모");
		assertThat(after.region()).isEqualTo(before.region());
		assertThat(after.transport()).isEqualTo(before.transport());
		assertThat(after.origin()).isEqualTo(before.origin());
		assertThat(after.timing().departureTime()).isEqualTo(before.timing().departureTime());
		assertThat(after.startDate()).isEqualTo(before.startDate());
	}

	@Test
	@DisplayName("AC-ED-O2·A5 commit(REPLACE 2번): 옛 행은 사라지고 새 행(EDIT·미완료·이유 null)이 같은 위치에 생긴다")
	void commitReplaceCreatesNewRow() {
		EditScenario original = EditFixtures.scenario().build();
		Journey journey = givenJourney(original);
		EditScenario result = EditFixtures.scenario().spots(1, 6, 3, 4, 5).build();
		EditCommit commit = commitOf(baseOf(journey), result, Arrays.asList(101L, null, 103L, 104L, 105L),
				Arrays.asList(AddedVia.INITIAL, AddedVia.EDIT, AddedVia.INITIAL, AddedVia.INITIAL, AddedVia.INITIAL),
				EditType.MANUAL_EDIT, 1, ids());

		JourneyResponseDto response = service.commit(JOURNEY_ID, commit);

		assertThat(journey.findItem(102L)).as("옛 행은 삭제된다").isEmpty();
		JourneyItem replaced = sorted(journey).get(1);
		assertThat(replaced.getItemId()).isNotNull().isNotEqualTo(102L);
		assertThat(replaced.getSeqNo()).isEqualTo(2);
		assertThat(replaced.getPlaceRef().getPlaceRefId()).isEqualTo(spot6().placeRefId());
		assertThat(replaced.getPlaceName()).isEqualTo(spot6().name());
		assertThat(replaced.getCategory()).isEqualTo(spot6().category());
		assertThat(replaced.getPoint().getLat()).isEqualTo(spot6().point().lat());
		assertThat(replaced.getAddedVia()).isEqualTo(AddedVia.EDIT);
		assertThat(replaced.isCompleted()).isFalse();
		assertThat(replaced.getRecommendReason()).isNull();
		assertThat(response.items().get(1).itemId()).isEqualTo(replaced.getItemId());
	}

	private static Spot spot6() {
		return EditFixtures.spot(6);
	}

	@Test
	@DisplayName("AC-ED-O3 commit(REORDER): 모든 항목의 itemId 가 유지되고 seqNo 만 바뀐다(순서 교환)")
	void commitReorderKeepsItemIds() {
		Journey journey = givenJourney(EditFixtures.scenario().build());
		EditScenario result = EditFixtures.scenario().spots(1, 2, 4, 3, 5).build();
		EditCommit commit = commitOf(baseOf(journey), result, ids(101L, 102L, 104L, 103L, 105L), initial(5),
				EditType.MANUAL_EDIT, 2, ids());

		JourneyResponseDto response = service.commit(JOURNEY_ID, commit);

		assertThat(response.items()).extracting(JourneyItemResponseDto::itemId)
				.containsExactly(101L, 102L, 104L, 103L, 105L);
		assertThat(response.items()).extracting(JourneyItemResponseDto::seqNo).containsExactly(1, 2, 3, 4, 5);
		assertThat(journey.findItem(104L).orElseThrow().getSeqNo()).isEqualTo(3);
		assertThat(journey.findItem(103L).orElseThrow().getSeqNo()).isEqualTo(4);
		assertThat(response.reasonStatus()).isEqualTo(ReasonStatus.DONE);
	}

	@Test
	@DisplayName("AC-ED-O4 commit(ADD): 새 행은 LOCAL_ADD·미완료·이유 null 이고 위치에 맞는 seqNo 를 받는다")
	void commitAddCreatesNewRow() {
		Journey journey = givenJourney(EditFixtures.scenario().build());
		EditScenario result = EditFixtures.scenario().spots(1, 2, 6, 3, 4, 5).build();
		EditCommit commit = commitOf(baseOf(journey), result, Arrays.asList(101L, 102L, null, 103L, 104L, 105L),
				Arrays.asList(AddedVia.INITIAL, AddedVia.INITIAL, AddedVia.LOCAL_ADD, AddedVia.INITIAL,
						AddedVia.INITIAL, AddedVia.INITIAL), EditType.LOCAL_ADD, 2, ids());

		JourneyResponseDto response = service.commit(JOURNEY_ID, commit);

		JourneyItemResponseDto added = response.items().get(2);
		assertThat(added.seqNo()).isEqualTo(3);
		assertThat(added.itemId()).isNotNull();
		assertThat(added.addedVia()).isEqualTo(AddedVia.LOCAL_ADD);
		assertThat(added.completed()).isFalse();
		assertThat(added.recommendReason()).isNull();
		assertThat(added.placeRefId()).isEqualTo(spot6().placeRefId());
		assertThat(response.items()).extracting(JourneyItemResponseDto::seqNo).containsExactly(1, 2, 3, 4, 5, 6);
		assertThat(response.reasonStatus()).as("ADD 가 있으면 새 항목의 이유를 만들기 위해 PENDING 으로 돌아간다")
				.isEqualTo(ReasonStatus.PENDING);
	}

	@Test
	@DisplayName("AC-ED-C2 commit: 완료 항목은 완료 상태·시각이 그대로 유지된다")
	void commitKeepsCompletedFlags() {
		EditScenario original = EditFixtures.scenario().completed(1, 2).build();
		Journey journey = givenJourney(original);
		EditScenario result = EditFixtures.scenario().spots(1, 2, 3, 5).completed(1, 2).build();
		EditCommit commit = commitOf(baseOf(journey), result, ids(101L, 102L, 103L, 105L), initial(4),
				EditType.MANUAL_EDIT, 3, ids(104L));

		JourneyResponseDto response = service.commit(JOURNEY_ID, commit);

		assertThat(response.items()).extracting(JourneyItemResponseDto::completed)
				.containsExactly(true, true, false, false);
		assertThat(response.items().get(0).arrivalTime().toInstant())
				.isEqualTo(original.row(1).arrival().toInstant());
		assertThat(response.items().get(1).departureTime().toInstant())
				.isEqualTo(original.row(2).departure().toInstant());
	}

	// ---- commit: 순서·로그 ----

	@Test
	@DisplayName("commit 호출 순서: 잠금 → 소유권 → 편집 이력 저장 → 이벤트 발행(잠금이 첫 줄)")
	void commitOrderIsLockOwnerLogEvent() {
		Journey journey = givenJourney(EditFixtures.scenario().build());
		EditScenario result = EditFixtures.scenario().spots(1, 2, 3, 4, 5, 6).build();
		EditCommit commit = commitOf(baseOf(journey), result, Arrays.asList(101L, 102L, 103L, 104L, 105L, null),
				Arrays.asList(AddedVia.INITIAL, AddedVia.INITIAL, AddedVia.INITIAL, AddedVia.INITIAL,
						AddedVia.INITIAL, AddedVia.LOCAL_ADD), EditType.LOCAL_ADD, 5, ids());

		service.commit(JOURNEY_ID, commit);

		InOrder order = inOrder(journeyRepository, currentUserProvider, journeyEditLogRepository, eventPublisher);
		order.verify(journeyRepository).lockByJourneyId(JOURNEY_ID);
		order.verify(currentUserProvider, atLeastOnce()).assertOwner(OWNER_ID);
		order.verify(journeyEditLogRepository).save(any(JourneyEditLog.class));
		order.verify(eventPublisher).publishEvent(any(JourneyEditedEvent.class));
	}

	@Test
	@DisplayName("AC-ED-A2 commit: journey_edit_log 정확히 1행(REMOVE → manual_edit), reason_text·reason_codes 는 null 이다")
	void commitWritesExactlyOneEditLogRow() {
		Journey journey = givenJourney(EditFixtures.scenario().build());

		service.commit(JOURNEY_ID, removeThirdCommit(baseOf(journey)));

		ArgumentCaptor<JourneyEditLog> captor = ArgumentCaptor.forClass(JourneyEditLog.class);
		verify(journeyEditLogRepository, times(1)).save(captor.capture());
		JourneyEditLog row = captor.getValue();
		assertThat(row.getJourney()).isSameAs(journey);
		assertThat(row.getEditType()).isEqualTo(EditType.MANUAL_EDIT);
		assertThat(row.getReasonText()).isNull();
		assertThat(row.getReasonCodes()).isNull();
		assertThat(row.getBeforeSnapshot()).isNotBlank();
		assertThat(row.getAfterSnapshot()).isNotBlank();
	}

	@Test
	@DisplayName("AC-ED-A2 commit: ADD 만이면 edit_type=local_add 다(commit.editType 을 그대로 기록)")
	void commitRecordsLocalAddType() {
		Journey journey = givenJourney(EditFixtures.scenario().build());
		EditScenario result = EditFixtures.scenario().spots(1, 2, 3, 4, 5, 6).build();
		EditCommit commit = commitOf(baseOf(journey), result, Arrays.asList(101L, 102L, 103L, 104L, 105L, null),
				Arrays.asList(AddedVia.INITIAL, AddedVia.INITIAL, AddedVia.INITIAL, AddedVia.INITIAL,
						AddedVia.INITIAL, AddedVia.LOCAL_ADD), EditType.LOCAL_ADD, 5, ids());

		service.commit(JOURNEY_ID, commit);

		ArgumentCaptor<JourneyEditLog> captor = ArgumentCaptor.forClass(JourneyEditLog.class);
		verify(journeyEditLogRepository).save(captor.capture());
		assertThat(captor.getValue().getEditType()).isEqualTo(EditType.LOCAL_ADD);
	}

	@Test
	@DisplayName("AC-ED-A2 스냅샷 JSON: 키가 fromSeqNo·departureTime·originTravelMin·returnTravelMin·returnArrivalTime·items 이고 fromSeqNo=firstChanged+1, 변경 없는 앞 항목은 없다")
	void snapshotsHaveFixedKeysAndAffectedRangeOnly() {
		EditScenario original = EditFixtures.scenario().build();
		Journey journey = givenJourney(original);

		service.commit(JOURNEY_ID, removeThirdCommit(baseOf(journey)));

		ArgumentCaptor<JourneyEditLog> captor = ArgumentCaptor.forClass(JourneyEditLog.class);
		verify(journeyEditLogRepository).save(captor.capture());
		JsonNode before = ApiJson.parse(captor.getValue().getBeforeSnapshot());
		JsonNode after = ApiJson.parse(captor.getValue().getAfterSnapshot());
		for (JsonNode snapshot : List.of(before, after)) {
			assertThat(ApiJson.keys(snapshot)).containsExactlyInAnyOrder("fromSeqNo", "departureTime",
					"originTravelMin", "returnTravelMin", "returnArrivalTime", "items");
			assertThat(snapshot.get("fromSeqNo").intValue()).isEqualTo(3);
			assertThat(snapshot.get("departureTime").stringValue()).endsWith("+09:00");
			assertThat(snapshot.get("returnArrivalTime").stringValue()).endsWith("+09:00");
		}
		assertThat(before.get("items")).hasSize(3);
		assertThat(before.get("items").get(0).get("itemId").longValue()).isEqualTo(103L);
		assertThat(before.get("items").get(0).get("seqNo").intValue()).isEqualTo(3);
		assertThat(after.get("items")).hasSize(2);
		assertThat(after.get("items").get(0).get("itemId").longValue()).isEqualTo(104L);
		assertThat(after.get("items").get(0).get("seqNo").intValue()).isEqualTo(3);
		JsonNode firstItem = before.get("items").get(0);
		assertThat(ApiJson.keys(firstItem)).containsExactlyInAnyOrder("itemId", "seqNo", "placeType", "placeRefId",
				"placeName", "category", "lat", "lng", "arrivalTime", "departureTime", "durationMin",
				"travelTimeToNextMin", "travelEstimated", "completed", "addedVia");
		assertThat(firstItem.get("lat").doubleValue()).isEqualTo(original.row(3).spot().point().lat());
		assertThat(firstItem.get("lng").doubleValue()).isEqualTo(original.row(3).spot().point().lng());
		assertThat(firstItem.get("arrivalTime").stringValue()).endsWith("+09:00");
		assertThat(OffsetDateTime.parse(before.get("returnArrivalTime").stringValue()).toInstant())
				.isEqualTo(original.returnArrival().toInstant());
		assertThat(OffsetDateTime.parse(before.get("departureTime").stringValue()).toInstant())
				.isEqualTo(original.departure().toInstant());
		assertThat(before.get("originTravelMin").intValue()).isEqualTo(original.originTravelMin());
		assertThat(before.get("returnTravelMin").intValue()).isEqualTo(original.returnTravelMin());
	}

	@Test
	@DisplayName("AC-ED-A12 변경 없는 commit 도 edit_log 1행이고 스냅샷 items 는 빈 배열, 이벤트·PENDING 전이는 없다")
	void unchangedCommitStillWritesLog() {
		Journey journey = givenJourney(EditFixtures.scenario().build());
		EditScenario same = EditFixtures.scenario().build();
		EditCommit commit = commitOf(baseOf(journey), same, ids(101L, 102L, 103L, 104L, 105L), initial(5),
				EditType.MANUAL_EDIT, 5, ids());

		JourneyResponseDto response = service.commit(JOURNEY_ID, commit);

		ArgumentCaptor<JourneyEditLog> captor = ArgumentCaptor.forClass(JourneyEditLog.class);
		verify(journeyEditLogRepository, times(1)).save(captor.capture());
		assertThat(ApiJson.parse(captor.getValue().getBeforeSnapshot()).get("items")).isEmpty();
		assertThat(ApiJson.parse(captor.getValue().getAfterSnapshot()).get("items")).isEmpty();
		verifyNoInteractions(eventPublisher, eventLogRepository);
		assertThat(response.reasonStatus()).isEqualTo(ReasonStatus.DONE);
		assertThat(response.items()).extracting(JourneyItemResponseDto::itemId)
				.containsExactly(101L, 102L, 103L, 104L, 105L);
	}

	// ---- commit: event_log ----

	@Test
	@DisplayName("AC-ED-A3 REMOVE 연산마다 journey_item_removed 정확히 1행: user_id·session_id·journey_id, payload 키가 journeyId·itemId·placeName")
	void removeWritesOneEventLogRowPerRemoval() {
		Journey journey = givenJourney(EditFixtures.scenario().build());
		EditScenario result = EditFixtures.scenario().spots(1, 3, 5).build();
		EditCommit commit = commitOf(baseOf(journey), result, ids(101L, 103L, 105L), initial(3),
				EditType.MANUAL_EDIT, 1, ids(102L, 104L));

		service.commit(JOURNEY_ID, commit);

		ArgumentCaptor<EventLog> captor = ArgumentCaptor.forClass(EventLog.class);
		verify(eventLogRepository, times(2)).save(captor.capture());
		List<EventLog> rows = captor.getAllValues();
		assertThat(rows).extracting(EventLog::getEventType).containsOnly("journey_item_removed");
		assertThat(rows).extracting(EventLog::getUserId).containsOnly(OWNER_ID);
		assertThat(rows).extracting(EventLog::getSessionId).containsOnly(SESSION_ID);
		assertThat(rows).extracting(EventLog::getJourneyId).containsOnly(JOURNEY_ID);
		JsonNode first = ApiJson.parse(rows.get(0).getPayload());
		JsonNode second = ApiJson.parse(rows.get(1).getPayload());
		assertThat(ApiJson.keys(first)).containsExactly("itemId", "journeyId", "placeName");
		assertThat(first.get("itemId").longValue()).isEqualTo(102L);
		assertThat(first.get("placeName").stringValue()).isEqualTo(EditFixtures.spot(2).name());
		assertThat(first.get("journeyId").stringValue()).isEqualTo(JOURNEY_ID.toString());
		assertThat(second.get("itemId").longValue()).isEqualTo(104L);
		assertThat(second.get("placeName").stringValue()).isEqualTo(EditFixtures.spot(4).name());
	}

	@Test
	@DisplayName("AC-ED-A3 REPLACE·ADD·REORDER 만 있으면 event_log 행을 만들지 않는다")
	void nonRemoveOperationsWriteNoEventLog() {
		Journey journey = givenJourney(EditFixtures.scenario().build());
		EditScenario result = EditFixtures.scenario().spots(1, 6, 3, 4, 5).build();
		EditCommit commit = commitOf(baseOf(journey), result, Arrays.asList(101L, null, 103L, 104L, 105L),
				Arrays.asList(AddedVia.INITIAL, AddedVia.EDIT, AddedVia.INITIAL, AddedVia.INITIAL, AddedVia.INITIAL),
				EditType.MANUAL_EDIT, 1, ids());

		service.commit(JOURNEY_ID, commit);

		verifyNoInteractions(eventLogRepository);
	}

	// ---- commit: 이벤트(Step E 대상) ----

	@Test
	@DisplayName("AC-ED-S1 REPLACE + ADD: reasonStatus 가 PENDING 이 되고 이벤트 1건의 대상은 새 두 행뿐, 유지 항목의 이유는 그대로다")
	void replaceAndAddTargetOnlyNewRows() {
		EditScenario original = EditFixtures.scenario().build();
		Journey journey = givenJourney(original);
		EditScenario result = EditFixtures.scenario().spots(1, 6, 3, 4, 5, 7).build();
		EditCommit commit = commitOf(baseOf(journey), result, Arrays.asList(101L, null, 103L, 104L, 105L, null),
				Arrays.asList(AddedVia.INITIAL, AddedVia.EDIT, AddedVia.INITIAL, AddedVia.INITIAL, AddedVia.INITIAL,
						AddedVia.LOCAL_ADD), EditType.MANUAL_EDIT, 1, ids());

		JourneyResponseDto response = service.commit(JOURNEY_ID, commit);

		ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
		verify(eventPublisher, times(1)).publishEvent(captor.capture());
		JourneyEditedEvent event = (JourneyEditedEvent) captor.getValue();
		long newSecond = sorted(journey).get(1).getItemId();
		long newLast = sorted(journey).get(5).getItemId();
		assertThat(event.targetItemIds()).isEqualTo(Set.of(newSecond, newLast));
		assertThat(event.journeyId()).isEqualTo(JOURNEY_ID);
		assertThat(event.userId()).isEqualTo(OWNER_ID);
		assertThat(event.sessionId()).isEqualTo(SESSION_ID);
		assertThat(event.revision()).isEqualTo(LOG_ID);
		assertThat(event.snapshot()).isEqualTo(response);
		assertThat(response.reasonStatus()).isEqualTo(ReasonStatus.PENDING);
		assertThat(response.items().get(1).recommendReason()).isNull();
		assertThat(response.items().get(5).recommendReason()).isNull();
		assertThat(response.items().get(0).recommendReason()).isEqualTo(original.row(1).reason());
		assertThat(response.items().get(2).recommendReason()).isEqualTo(original.row(3).reason());
		assertThat(response.items().get(4).recommendReason()).isEqualTo(original.row(5).reason());
	}

	@Test
	@DisplayName("AC-ED-S2 REMOVE·REORDER 만이고 편집 전 DONE 이면 이벤트 0건, reasonStatus 는 DONE 유지")
	void removeAndReorderOnlyPublishNoEvent() {
		Journey journey = givenJourney(EditFixtures.scenario().build());
		EditScenario result = EditFixtures.scenario().spots(2, 1, 4, 5).build();
		EditCommit commit = commitOf(baseOf(journey), result, ids(102L, 101L, 104L, 105L), initial(4),
				EditType.MANUAL_EDIT, 0, ids(103L));

		JourneyResponseDto response = service.commit(JOURNEY_ID, commit);

		verify(eventPublisher, never()).publishEvent(any(Object.class));
		assertThat(response.reasonStatus()).isEqualTo(ReasonStatus.DONE);
		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.DONE);
	}

	@Test
	@DisplayName("AC-ED-S3 편집 전 FAILED 이면 이유가 NULL 인 유지 항목도 대상이다(이유가 있는 항목은 제외, 새 행 포함)")
	void failedStatusAddsNullReasonKeptItemsToTargets() {
		Journey journey = givenJourney(EditFixtures.scenario().reasonStatus(ReasonStatus.FAILED).build());
		journey.getItems().get(0).updateReason(null);
		journey.getItems().get(1).updateReason(null);
		EditScenario result = EditFixtures.scenario().spots(1, 2, 3, 4, 6).build();
		EditCommit commit = commitOf(baseOf(journey), result, Arrays.asList(101L, 102L, 103L, 104L, null),
				Arrays.asList(AddedVia.INITIAL, AddedVia.INITIAL, AddedVia.INITIAL, AddedVia.INITIAL, AddedVia.EDIT),
				EditType.MANUAL_EDIT, 4, ids());

		service.commit(JOURNEY_ID, commit);

		ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
		verify(eventPublisher, times(1)).publishEvent(captor.capture());
		JourneyEditedEvent event = (JourneyEditedEvent) captor.getValue();
		long newRow = sorted(journey).get(4).getItemId();
		assertThat(event.targetItemIds()).isEqualTo(Set.of(101L, 102L, newRow));
		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.PENDING);
	}

	@Test
	@DisplayName("AC-ED-S3 편집 전 PENDING 이고 REMOVE 만이어도 이유가 NULL 인 유지 항목이 있으면 대상이 있어 이벤트가 발행된다")
	void pendingStatusWithRemoveOnlyStillTargetsNullReasons() {
		Journey journey = givenJourney(
				EditFixtures.scenario().reasonStatus(ReasonStatus.PENDING).withoutReasons().build());
		EditCommit commit = removeThirdCommit(baseOf(journey));

		service.commit(JOURNEY_ID, commit);

		ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
		verify(eventPublisher, times(1)).publishEvent(captor.capture());
		assertThat(((JourneyEditedEvent) captor.getValue()).targetItemIds()).isEqualTo(Set.of(101L, 102L, 104L, 105L));
		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.PENDING);
	}

	@Test
	@DisplayName("AC-ED-S3 편집 전 DONE 이면 이유가 NULL 인 유지 항목은 대상이 아니다(새 행만)")
	void doneStatusDoesNotTargetKeptNullReasons() {
		Journey journey = givenJourney(EditFixtures.scenario().build());
		journey.getItems().get(0).updateReason(null);
		EditScenario result = EditFixtures.scenario().spots(1, 2, 3, 4, 5, 6).build();
		EditCommit commit = commitOf(baseOf(journey), result, Arrays.asList(101L, 102L, 103L, 104L, 105L, null),
				Arrays.asList(AddedVia.INITIAL, AddedVia.INITIAL, AddedVia.INITIAL, AddedVia.INITIAL,
						AddedVia.INITIAL, AddedVia.LOCAL_ADD), EditType.LOCAL_ADD, 5, ids());

		service.commit(JOURNEY_ID, commit);

		ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
		verify(eventPublisher).publishEvent(captor.capture());
		assertThat(((JourneyEditedEvent) captor.getValue()).targetItemIds())
				.containsExactly(sorted(journey).get(5).getItemId());
	}

	// ---- commit: 거절 ----

	@Test
	@DisplayName("AC-ED-A6 지문이 로드 때와 다르면 409 INVALID_STATUS_TRANSITION(동시 변경 메시지), 아무것도 바꾸지 않는다")
	void staleFingerprintIsConflict() {
		Journey journey = givenJourney(EditFixtures.scenario().build());
		EditCommit stale = new EditCommit("stale-fingerprint", EditType.MANUAL_EDIT,
				removeThirdCommit(baseOf(journey)).items(), 20, true, 30, false, 2, ids(103L));

		assertBusiness(() -> service.commit(JOURNEY_ID, stale), ErrorCode.INVALID_STATUS_TRANSITION,
				CONFLICT_MESSAGE);

		assertThat(idsOf(journey)).containsExactly(101L, 102L, 103L, 104L, 105L);
		assertThat(seqNosOf(journey)).containsExactly(1, 2, 3, 4, 5);
		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.DONE);
		assertNothingWritten();
	}

	@Test
	@DisplayName("AC-ED-A6 읽은 뒤 다른 요청이 완료를 토글했으면 같은 commit 도 409 다(지문에 completed 포함)")
	void completionToggleBetweenReadAndWriteIsConflict() {
		Journey journey = givenJourney(EditFixtures.scenario().build());
		EditCommit commit = removeThirdCommit(baseOf(journey));
		journey.getItems().get(4).markCompleted();

		assertBusiness(() -> service.commit(JOURNEY_ID, commit), ErrorCode.INVALID_STATUS_TRANSITION,
				CONFLICT_MESSAGE);

		assertThat(idsOf(journey)).containsExactly(101L, 102L, 103L, 104L, 105L);
		assertNothingWritten();
	}

	@Test
	@DisplayName("AC-ED-A6 변경이 없었다면 지문이 일치해 통과한다(지문 형식은 읽기·쓰기가 같다)")
	void matchingFingerprintPasses() {
		Journey journey = givenJourney(EditFixtures.scenario().completed(1).build());
		EditCommit commit = commitOf(baseOf(journey),
				EditFixtures.scenario().spots(1, 2, 4, 5).completed(1).build(), ids(101L, 102L, 104L, 105L),
				initial(4), EditType.MANUAL_EDIT, 2, ids(103L));

		JourneyResponseDto response = service.commit(JOURNEY_ID, commit);

		assertThat(response.items()).hasSize(4);
	}

	@Test
	@DisplayName("AC-ED-A9 commit 은 소유권을 다시 확인한다: 남의 Journey·소유자 NULL 은 403 이고 지문 검사(409)보다 먼저다")
	void commitRechecksOwnershipBeforeFingerprint() {
		Journey journey = givenJourney(EditFixtures.scenario().owner("someone-else").build());
		EditCommit stale = new EditCommit("stale", EditType.MANUAL_EDIT, removeThirdCommit(baseOf(journey)).items(),
				20, true, 30, false, 2, ids(103L));

		assertBusiness(() -> service.commit(JOURNEY_ID, stale), ErrorCode.FORBIDDEN, null);

		givenJourney(EditFixtures.scenario().owner(null).build());
		assertBusiness(() -> service.commit(JOURNEY_ID, stale), ErrorCode.FORBIDDEN, null);
		assertNothingWritten();
	}

	@Test
	@DisplayName("commit: 없는 Journey 는 404 JOURNEY_NOT_FOUND 다")
	void commitMissingJourney() {
		given(journeyRepository.lockByJourneyId(JOURNEY_ID)).willReturn(Optional.empty());
		given(journeyRepository.findWithItemsByJourneyId(JOURNEY_ID)).willReturn(Optional.empty());
		EditCommit commit = removeThirdCommit(EditFixtures.scenario().build().base());

		assertBusiness(() -> service.commit(JOURNEY_ID, commit), ErrorCode.JOURNEY_NOT_FOUND, null);
	}

	// ---- EDT-04·07 ----

	@Test
	@DisplayName("AC-ED-M1 complete: 항목만 completed=true 가 되고 다른 항목·헤더는 불변이며 18필드 DTO 를 돌려준다(save 호출 없음)")
	void completeMarksOnlyThatItem() {
		Journey journey = givenJourney(EditFixtures.scenario().status(JourneyStatus.IN_PROGRESS).build());

		JourneyItemResponseDto response = service.complete(JOURNEY_ID, 103L);

		assertThat(response.itemId()).isEqualTo(103L);
		assertThat(response.completed()).isTrue();
		assertThat(sorted(journey)).extracting(JourneyItem::isCompleted)
				.containsExactly(false, false, true, false, false);
		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.DONE);
		assertThat(journey.getStatus()).isEqualTo(JourneyStatus.IN_PROGRESS);
		verify(journeyRepository, never()).save(any(Journey.class));
		verify(journeyRepository, never()).saveAndFlush(any(Journey.class));
		verifyNoInteractions(journeyEditLogRepository, eventLogRepository, eventPublisher);
	}

	@Test
	@DisplayName("AC-ED-M1 uncomplete: completed=false 가 된다")
	void uncompleteClearsFlag() {
		Journey journey = givenJourney(EditFixtures.scenario().completed(2).build());

		JourneyItemResponseDto response = service.uncomplete(JOURNEY_ID, 102L);

		assertThat(response.completed()).isFalse();
		assertThat(journey.getItems()).extracting(JourneyItem::isCompleted).containsOnly(false);
	}

	@Test
	@DisplayName("AC-ED-M2 이미 완료인 항목의 complete, 이미 미완료인 항목의 uncomplete 는 예외 없이 같은 응답이다(멱등)")
	void toggleIsIdempotent() {
		givenJourney(EditFixtures.scenario().completed(1).build());

		JourneyItemResponseDto first = service.complete(JOURNEY_ID, 101L);
		JourneyItemResponseDto second = service.complete(JOURNEY_ID, 101L);
		JourneyItemResponseDto notCompleted = service.uncomplete(JOURNEY_ID, 102L);

		assertThat(second).isEqualTo(first);
		assertThat(first.completed()).isTrue();
		assertThat(notCompleted.completed()).isFalse();
	}

	@Test
	@DisplayName("AC-ED-M8 서비스는 Journey.findItem 으로 항목을 찾아 변경하고 save 를 호출하지 않는다(변경 감지)")
	void completeUsesFindItem() {
		Journey journey = spy(EditFixtures.scenario().build().toEntity());
		givenJourney(journey);

		service.complete(JOURNEY_ID, 104L);

		verify(journey).findItem(104L);
		verify(journeyRepository, never()).save(any(Journey.class));
	}

	@Test
	@DisplayName("AC-ED-M3 complete·uncomplete: 이 Journey 에 없는 itemId 는 404 JOURNEY_ITEM_NOT_FOUND, DB 변경 없음")
	void unknownItemIsNotFound() {
		Journey journey = givenJourney(EditFixtures.scenario().build());

		assertBusiness(() -> service.complete(JOURNEY_ID, 999L), ErrorCode.JOURNEY_ITEM_NOT_FOUND, null);
		assertBusiness(() -> service.uncomplete(JOURNEY_ID, 999L), ErrorCode.JOURNEY_ITEM_NOT_FOUND, null);

		assertThat(journey.getItems()).extracting(JourneyItem::isCompleted).containsOnly(false);
	}

	@Test
	@DisplayName("AC-ED-M4 우선순위: Journey 404 → 소유권 403(항목이 없는 id 여도) → 종료 409 → 항목 404")
	void completeErrorPrecedence() {
		given(journeyRepository.findWithItemsByJourneyId(JOURNEY_ID)).willReturn(Optional.empty());
		assertBusiness(() -> service.complete(JOURNEY_ID, 999L), ErrorCode.JOURNEY_NOT_FOUND, null);

		givenJourney(EditFixtures.scenario().owner("someone-else").status(JourneyStatus.COMPLETED).build());
		assertBusiness(() -> service.complete(JOURNEY_ID, 999L), ErrorCode.FORBIDDEN, null);
		assertBusiness(() -> service.uncomplete(JOURNEY_ID, 999L), ErrorCode.FORBIDDEN, null);

		givenJourney(EditFixtures.scenario().status(JourneyStatus.COMPLETED).build());
		assertBusiness(() -> service.complete(JOURNEY_ID, 999L), ErrorCode.INVALID_STATUS_TRANSITION, CLOSED_MESSAGE);
		assertBusiness(() -> service.uncomplete(JOURNEY_ID, 101L), ErrorCode.INVALID_STATUS_TRANSITION,
				CLOSED_MESSAGE);
	}

	@Test
	@DisplayName("AC-ED-M5 complete: PLANNING·IN_PROGRESS 는 허용된다")
	void completeAllowedInPlanningAndInProgress() {
		givenJourney(EditFixtures.scenario().status(JourneyStatus.PLANNING).build());
		assertThat(service.complete(JOURNEY_ID, 101L).completed()).isTrue();

		givenJourney(EditFixtures.scenario().status(JourneyStatus.IN_PROGRESS).build());
		assertThat(service.complete(JOURNEY_ID, 101L).completed()).isTrue();
	}

	// ---- P5·D5: 트랜잭션 경계 ----

	@Test
	@DisplayName("AC-ED-P5·D5 클래스는 readOnly=true, commit·complete·uncomplete 만 쓰기 @Transactional(REQUIRED), loadEditable·loadReadable 에는 메서드 어노테이션이 없다")
	void transactionBoundaries() throws NoSuchMethodException {
		Transactional onClass = JourneyEditService.class.getAnnotation(Transactional.class);
		assertThat(onClass).isNotNull();
		assertThat(onClass.readOnly()).isTrue();

		for (String name : List.of("commit", "complete", "uncomplete")) {
			Method method = Arrays.stream(JourneyEditService.class.getDeclaredMethods())
					.filter(candidate -> candidate.getName().equals(name)).findFirst().orElseThrow();
			Transactional tx = method.getAnnotation(Transactional.class);
			assertThat(tx).as("%s 의 @Transactional", name).isNotNull();
			assertThat(tx.readOnly()).as("%s readOnly", name).isFalse();
			assertThat(tx.propagation().name()).as("%s propagation", name).isEqualTo("REQUIRED");
		}
		for (String name : List.of("loadEditable", "loadReadable")) {
			Method method = JourneyEditService.class.getMethod(name, UUID.class);
			assertThat(method.getAnnotation(Transactional.class)).as("%s 메서드 어노테이션", name).isNull();
		}
	}
}
