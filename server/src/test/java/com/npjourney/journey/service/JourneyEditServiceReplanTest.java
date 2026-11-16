package com.npjourney.journey.service;

import static com.npjourney.journey.integration.EditFixtures.JOURNEY_ID;
import static com.npjourney.journey.integration.EditFixtures.OWNER_ID;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.EditType;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.enums.ReplanReason;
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
import com.npjourney.record.repository.EventLogRepository;
import java.lang.reflect.Method;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.atomic.AtomicLong;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.context.ApplicationEventPublisher;
import org.springframework.test.util.ReflectionTestUtils;
import tools.jackson.databind.JsonNode;

/**
 * JourneyEditService.commit 의 재계획 확장(AC-RP-Y2·Y3, A2·A3·A4·A5·A6·A9·A10·F2 의 DB 비의존 부분·S1 대상 계산).
 * Repository·이벤트 발행기는 Mockito mock 이다. DB 가 필요한 항목(잠금 경합 A8, 한 트랜잭션 롤백 A7, UPDATE 건수 F2,
 * 쿼리 수 A11, updated_at)은 2차 Testcontainers 통합 테스트로 넘긴다.
 */
@DisplayName("JourneyEditService 재계획 확장 (AC-RP-Y2·Y3, Spring 없음: Repository mock)")
class JourneyEditServiceReplanTest {

	private static final long LOG_ID = 91L;
	private static final long FIRST_NEW_ITEM_ID = 2_000L;
	private static final OffsetDateTime NEW_DEPARTURE = OffsetDateTime.parse("2026-10-17T09:30:00+09:00");

	private JourneyRepository journeyRepository;
	private JourneyEditLogRepository journeyEditLogRepository;
	private EventLogRepository eventLogRepository;
	private ApplicationEventPublisher eventPublisher;
	private JourneyEditService service;
	private final AtomicLong nextItemId = new AtomicLong(FIRST_NEW_ITEM_ID);

	@BeforeEach
	void setUp() {
		journeyRepository = mock(JourneyRepository.class);
		journeyEditLogRepository = mock(JourneyEditLogRepository.class);
		eventLogRepository = mock(EventLogRepository.class);
		eventPublisher = mock(ApplicationEventPublisher.class);
		CurrentUserProvider currentUser = new FixedUser(OWNER_ID);
		service = new JourneyEditService(journeyRepository, journeyEditLogRepository, eventLogRepository,
				eventPublisher, currentUser);
		given(journeyEditLogRepository.save(any(JourneyEditLog.class))).willAnswer(invocation -> {
			JourneyEditLog saved = invocation.getArgument(0);
			ReflectionTestUtils.setField(saved, "logId", LOG_ID);
			return saved;
		});
	}

	private static final class FixedUser implements CurrentUserProvider {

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

	// ---- 도우미 ----

	private Journey givenJourney(EditScenario scenario) {
		Journey journey = scenario.toEntity();
		given(journeyRepository.findWithItemsByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
		given(journeyRepository.lockByJourneyId(JOURNEY_ID)).willReturn(Optional.of(journey));
		doAnswer(invocation -> {
			assignIds(journey);
			return null;
		}).when(journeyRepository).flush();
		return journey;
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

	private static List<JourneyItem> sorted(Journey journey) {
		return journey.getItems().stream().sorted(Comparator.comparingInt(JourneyItem::getSeqNo)).toList();
	}

	/**
	 * 1·2번 완료 상태의 일정을 [1, 2, 6, 7, 8] 로 바꾸는 재계획 commit. 1·2번은 유지(keptItemId)하고 나머지는 새 행(REPLAN)이다.
	 * 결과 시각·이동은 처음부터 계산한 시나리오 값이므로 2번의 이동(leg(2→6))이 저장값(leg(2→3))과 다르다.
	 */
	private static EditCommit frozenReplanCommit(JourneyEditBase base, List<ReplanReason> codes, String text) {
		EditScenario result = EditFixtures.scenario().spots(1, 2, 6, 7, 8).completed(1, 2).build();
		List<Long> kept = Arrays.asList(101L, 102L, null, null, null);
		List<AddedVia> addedVia = List.of(AddedVia.INITIAL, AddedVia.INITIAL, AddedVia.REPLAN, AddedVia.REPLAN,
				AddedVia.REPLAN);
		return new EditCommit(base.fingerprint(), EditType.REPLAN, linesOf(result, kept, addedVia),
				result.originTravelMin(), result.originTravelEstimated(), result.returnTravelMin(),
				result.returnTravelEstimated(), 2, List.of(), codes, text, null);
	}

	/** 완료 항목이 없는 일정을 [6, 7, 8] 로 통째로 바꾸고 출발 시각을 departure 로 갱신하는 전체 재계획 commit. */
	private static EditCommit fullReplanCommit(JourneyEditBase base, OffsetDateTime departureOrNull) {
		EditScenario result = EditFixtures.scenario().spots(6, 7, 8).departure(NEW_DEPARTURE).build();
		List<Long> kept = Arrays.asList(null, null, null);
		List<AddedVia> addedVia = List.of(AddedVia.REPLAN, AddedVia.REPLAN, AddedVia.REPLAN);
		return new EditCommit(base.fingerprint(), EditType.REPLAN, linesOf(result, kept, addedVia),
				result.originTravelMin(), result.originTravelEstimated(), result.returnTravelMin(),
				result.returnTravelEstimated(), 0, List.of(), List.of(ReplanReason.DELAY), null, departureOrNull);
	}

	private static List<EditCommitItem> linesOf(EditScenario result, List<Long> kept, List<AddedVia> addedVia) {
		List<EditCommitItem> items = new ArrayList<>();
		for (Row row : result.rows()) {
			Spot spot = row.spot();
			int index = row.seqNo() - 1;
			items.add(new EditCommitItem(kept.get(index), spot.placeType(), spot.placeRefId(), spot.name(),
					spot.category(), spot.point().lat(), spot.point().lng(), spot.source(), null, addedVia.get(index),
					row.arrival(), row.departure(), row.stayMin(), row.travelToNextMin(), row.travelEstimated()));
		}
		return items;
	}

	private JourneyEditLog capturedLog() {
		ArgumentCaptor<JourneyEditLog> captor = ArgumentCaptor.forClass(JourneyEditLog.class);
		verify(journeyEditLogRepository, times(1)).save(captor.capture());
		return captor.getValue();
	}

	private static void assertBusiness(Runnable action, ErrorCode code) {
		assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class,
				error -> assertThat(error.errorCode()).isEqualTo(code));
	}

	// =====================================================================
	// Y2: 이력 · 헤더
	// =====================================================================

	@Test
	@DisplayName("AC-RP-Y2 REPLAN commit: journey_edit_log 에 edit_type=replan, reason_text=요청 텍스트, reason_codes=코드 이름 콤마 연결(공백 없음)")
	void replanCommitWritesReasonTextAndCodes() {
		Journey journey = givenJourney(EditFixtures.scenario().completed(1, 2).build());
		EditCommit commit = frozenReplanCommit(baseOf(journey),
				List.of(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST), "다리가 아파서 쉬고 싶어요");

		service.commit(JOURNEY_ID, commit);

		JourneyEditLog row = capturedLog();
		assertThat(row.getEditType()).isEqualTo(EditType.REPLAN);
		assertThat(row.getReasonText()).isEqualTo("다리가 아파서 쉬고 싶어요");
		assertThat(row.getReasonCodes()).isEqualTo("REDUCE_WALK,ADD_REST");
	}

	@Test
	@DisplayName("AC-RP-Y2 사유 코드만 있고 텍스트가 없으면 reason_text 는 null, 코드가 비어 있으면 reason_codes 는 null 이다")
	void nullableReasonColumns() {
		Journey journey = givenJourney(EditFixtures.scenario().completed(1, 2).build());

		service.commit(JOURNEY_ID, frozenReplanCommit(baseOf(journey), List.of(ReplanReason.ADD_REST), null));

		JourneyEditLog codesOnly = capturedLog();
		assertThat(codesOnly.getReasonText()).isNull();
		assertThat(codesOnly.getReasonCodes()).isEqualTo("ADD_REST");
	}

	@Test
	@DisplayName("AC-RP-Y2 코드가 빈 목록이고 텍스트만 있으면 reason_codes=null, reason_text=텍스트")
	void textOnlyReplanCommit() {
		Journey journey = givenJourney(EditFixtures.scenario().completed(1, 2).build());

		service.commit(JOURNEY_ID, frozenReplanCommit(baseOf(journey), List.of(), "그냥 쉬고 싶어요"));

		JourneyEditLog row = capturedLog();
		assertThat(row.getReasonText()).isEqualTo("그냥 쉬고 싶어요");
		assertThat(row.getReasonCodes()).isNull();
	}

	@Test
	@DisplayName("AC-RP-Y2 편집(9인자 commit)은 기존대로 reason_text·reason_codes 가 모두 null 이다")
	void editCommitKeepsNullReasonColumns() {
		Journey journey = givenJourney(EditFixtures.scenario().build());
		EditScenario result = EditFixtures.scenario().spots(1, 2, 4, 5).build();
		EditCommit commit = new EditCommit(baseOf(journey).fingerprint(), EditType.MANUAL_EDIT,
				linesOf(result, Arrays.asList(101L, 102L, 104L, 105L),
						List.of(AddedVia.INITIAL, AddedVia.INITIAL, AddedVia.INITIAL, AddedVia.INITIAL)),
				result.originTravelMin(), result.originTravelEstimated(), result.returnTravelMin(),
				result.returnTravelEstimated(), 2, List.of(103L));

		service.commit(JOURNEY_ID, commit);

		JourneyEditLog row = capturedLog();
		assertThat(row.getEditType()).isEqualTo(EditType.MANUAL_EDIT);
		assertThat(row.getReasonText()).isNull();
		assertThat(row.getReasonCodes()).isNull();
	}

	@Test
	@DisplayName("AC-RP-Y2 commit.departureTime 이 있으면 헤더 출발 시각이 그 값(+09:00)이 되고 before/after 스냅샷의 departureTime 이 다르다")
	void departureTimeUpdatesHeaderOnFullReplan() {
		EditScenario original = EditFixtures.scenario().build();
		Journey journey = givenJourney(original);

		JourneyResponseDto response = service.commit(JOURNEY_ID, fullReplanCommit(baseOf(journey), NEW_DEPARTURE));

		assertThat(journey.getDepartureTime().toInstant()).isEqualTo(NEW_DEPARTURE.toInstant());
		assertThat(response.timing().departureTime()).isEqualTo(NEW_DEPARTURE);
		assertThat(response.timing().departureTime().getOffset().getTotalSeconds()).isEqualTo(9 * 3600);
		JourneyEditLog row = capturedLog();
		JsonNode before = ApiJson.parse(row.getBeforeSnapshot());
		JsonNode after = ApiJson.parse(row.getAfterSnapshot());
		assertThat(before.get("fromSeqNo").intValue()).isEqualTo(1);
		assertThat(after.get("fromSeqNo").intValue()).isEqualTo(1);
		assertThat(OffsetDateTime.parse(before.get("departureTime").stringValue()).toInstant())
				.isEqualTo(original.departure().toInstant());
		assertThat(OffsetDateTime.parse(after.get("departureTime").stringValue()).toInstant())
				.isEqualTo(NEW_DEPARTURE.toInstant());
		assertThat(after.get("items")).hasSize(3);
	}

	@Test
	@DisplayName("AC-RP-Y2 commit.departureTime 이 null 이면 헤더 출발 시각·출발지는 그대로다(동결 구간이 있는 재계획·편집)")
	void nullDepartureTimeKeepsHeader() {
		EditScenario original = EditFixtures.scenario().completed(1, 2).build();
		Journey journey = givenJourney(original);

		JourneyResponseDto response = service.commit(JOURNEY_ID,
				frozenReplanCommit(baseOf(journey), List.of(ReplanReason.DELAY), null));

		assertThat(journey.getDepartureTime().toInstant()).isEqualTo(original.departure().toInstant());
		assertThat(response.timing().departureTime().toInstant()).isEqualTo(original.departure().toInstant());
		assertThat(response.origin().name()).isEqualTo(EditFixtures.ORIGIN_NAME);
		assertThat(response.origin().point()).isEqualTo(EditFixtures.ORIGIN);
	}

	// =====================================================================
	// Y3: reasonCodesOf
	// =====================================================================

	private static String reasonCodesOf(List<ReplanReason> codes) throws Exception {
		Method method = null;
		try {
			method = JourneyEditRecords.class.getDeclaredMethod("reasonCodesOf", List.class);
		}
		catch (NoSuchMethodException missing) {
			assertThat(method).as("JourneyEditRecords.reasonCodesOf(List<ReplanReason>) 가 아직 없다").isNotNull();
		}
		method.setAccessible(true);
		return (String) method.invoke(null, codes);
	}

	@Test
	@DisplayName("AC-RP-Y3 JourneyEditRecords.reasonCodesOf: 빈 목록은 null, 1개는 이름 그대로")
	void reasonCodesOfEmptyAndSingle() throws Exception {
		assertThat(reasonCodesOf(List.of())).isNull();
		assertThat(reasonCodesOf(List.of(ReplanReason.REDUCE_WALK))).isEqualTo("REDUCE_WALK");
	}

	@Test
	@DisplayName("AC-RP-Y3 JourneyEditRecords.reasonCodesOf: 여러 개는 콤마로 잇고 공백이 없으며 입력 순서를 보존한다")
	void reasonCodesOfMultiple() throws Exception {
		assertThat(reasonCodesOf(List.of(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST, ReplanReason.DELAY)))
				.isEqualTo("REDUCE_WALK,ADD_REST,DELAY");
		assertThat(reasonCodesOf(List.of(ReplanReason.WEATHER, ReplanReason.PREFER_TRANSIT)))
				.isEqualTo("WEATHER,PREFER_TRANSIT");
	}

	// =====================================================================
	// 남은 구간 교체 · event_log · Step E 대상 (AC-RP-A1·A3·A4·F2·S1·S2 의 단위 부분)
	// =====================================================================

	@Test
	@DisplayName("AC-RP-A3·F2 남은 구간(3~5번)은 삭제되고 새 행(addedVia=REPLAN·미완료·이유 null)이 생기며 동결 1·2번은 id·시각·완료·이유가 그대로다")
	void remainingSegmentIsReplacedAndFrozenItemsAreUntouched() {
		EditScenario original = EditFixtures.scenario().completed(1, 2).build();
		Journey journey = givenJourney(original);
		EditCommit commit = frozenReplanCommit(baseOf(journey), List.of(ReplanReason.DELAY), null);

		JourneyResponseDto response = service.commit(JOURNEY_ID, commit);

		List<JourneyItem> items = sorted(journey);
		assertThat(items).extracting(JourneyItem::getSeqNo).containsExactly(1, 2, 3, 4, 5);
		assertThat(items.get(0).getItemId()).isEqualTo(101L);
		assertThat(items.get(1).getItemId()).isEqualTo(102L);
		assertThat(journey.findItem(103L)).isEmpty();
		assertThat(journey.findItem(104L)).isEmpty();
		assertThat(journey.findItem(105L)).isEmpty();
		for (int index = 0; index < 2; index++) {
			Row stored = original.row(index + 1);
			JourneyItem item = items.get(index);
			assertThat(item.getArrivalTime().toInstant()).isEqualTo(stored.arrival().toInstant());
			assertThat(item.getDepartureTime().toInstant()).isEqualTo(stored.departure().toInstant());
			assertThat(item.getDurationMin()).isEqualTo(stored.stayMin());
			assertThat(item.isCompleted()).isTrue();
			assertThat(item.getRecommendReason()).isEqualTo(stored.reason());
			assertThat(item.getAddedVia()).isEqualTo(AddedVia.INITIAL);
		}
		assertThat(items.get(1).getTravelTimeToNextMin()).as("연결 항목의 이동만 갱신된다")
				.isEqualTo(EditFixtures.leg(EditFixtures.spot(2), EditFixtures.spot(6)).durationMin())
				.isNotEqualTo(original.row(2).travelToNextMin());
		for (int index = 2; index < 5; index++) {
			JourneyItem created = items.get(index);
			assertThat(created.getItemId()).isGreaterThanOrEqualTo(FIRST_NEW_ITEM_ID);
			assertThat(created.getAddedVia()).isEqualTo(AddedVia.REPLAN);
			assertThat(created.isCompleted()).isFalse();
			assertThat(created.getRecommendReason()).isNull();
		}
		assertThat(response.items()).extracting(JourneyItemResponseDto::seqNo).containsExactly(1, 2, 3, 4, 5);
	}

	@Test
	@DisplayName("AC-RP-A4 확정은 journey_item_removed event_log 를 만들지 않는다(REMOVE 연산이 아니다)")
	void replanWritesNoEventLogRows() {
		Journey journey = givenJourney(EditFixtures.scenario().completed(1, 2).build());

		service.commit(JOURNEY_ID, frozenReplanCommit(baseOf(journey), List.of(ReplanReason.DELAY), null));

		verifyNoInteractions(eventLogRepository);
	}

	@Test
	@DisplayName("AC-RP-S1·S2 Step E 이벤트 1건: 대상은 새 행 3개뿐이고 동결 항목의 이유는 보존, reasonStatus 는 PENDING, revision=edit_log id")
	void stepETargetsOnlyNewItems() {
		EditScenario original = EditFixtures.scenario().completed(1, 2).build();
		Journey journey = givenJourney(original);

		JourneyResponseDto response = service.commit(JOURNEY_ID,
				frozenReplanCommit(baseOf(journey), List.of(ReplanReason.DELAY), null));

		ArgumentCaptor<Object> captor = ArgumentCaptor.forClass(Object.class);
		verify(eventPublisher, times(1)).publishEvent(captor.capture());
		JourneyEditedEvent event = (JourneyEditedEvent) captor.getValue();
		Set<Long> newIds = Set.of(sorted(journey).get(2).getItemId(), sorted(journey).get(3).getItemId(),
				sorted(journey).get(4).getItemId());
		assertThat(event.targetItemIds()).isEqualTo(newIds);
		assertThat(event.revision()).isEqualTo(LOG_ID);
		assertThat(event.journeyId()).isEqualTo(JOURNEY_ID);
		assertThat(event.userId()).isEqualTo(OWNER_ID);
		assertThat(event.snapshot()).isEqualTo(response);
		assertThat(response.reasonStatus()).isEqualTo(ReasonStatus.PENDING);
		assertThat(response.items().get(0).recommendReason()).isEqualTo(original.row(1).reason());
		assertThat(response.items().get(1).recommendReason()).isEqualTo(original.row(2).reason());
		assertThat(response.items().get(2).recommendReason()).isNull();
	}

	@Test
	@DisplayName("AC-RP-F4·A3 전체 재계획: 이전 5개 행이 모두 삭제되고 새 행 3개(addedVia=REPLAN, 새 itemId)가 생기며 스냅샷 fromSeqNo=1 이다")
	void fullReplanReplacesAllRows() {
		Journey journey = givenJourney(EditFixtures.scenario().build());

		JourneyResponseDto response = service.commit(JOURNEY_ID, fullReplanCommit(baseOf(journey), NEW_DEPARTURE));

		for (long oldId = 101L; oldId <= 105L; oldId++) {
			assertThat(journey.findItem(oldId)).as("옛 행 %d", oldId).isEmpty();
		}
		assertThat(response.items()).hasSize(3);
		assertThat(response.items()).extracting(JourneyItemResponseDto::addedVia)
				.containsOnly(AddedVia.REPLAN);
		assertThat(response.items()).extracting(JourneyItemResponseDto::itemId)
				.allSatisfy(itemId -> assertThat(itemId).isGreaterThanOrEqualTo(FIRST_NEW_ITEM_ID));
		assertThat(response.items()).extracting(JourneyItemResponseDto::seqNo).containsExactly(1, 2, 3);
		assertThat(response.reasonStatus()).isEqualTo(ReasonStatus.PENDING);
	}

	@Test
	@DisplayName("AC-RP-A2 스냅샷: fromSeqNo = 동결 개수 + 1 이고 before 는 3~5번, after 는 새 3개이며 항목에 lat·lng 가 있고 출발지 좌표·메모는 없다")
	void snapshotCoversOnlyTheReplacedSegment() {
		Journey journey = givenJourney(EditFixtures.scenario().completed(1, 2).build());
		journey.updateMemo("비밀 메모");

		service.commit(JOURNEY_ID, frozenReplanCommit(baseOf(journey), List.of(ReplanReason.DELAY), null));

		JourneyEditLog row = capturedLog();
		JsonNode before = ApiJson.parse(row.getBeforeSnapshot());
		JsonNode after = ApiJson.parse(row.getAfterSnapshot());
		assertThat(before.get("fromSeqNo").intValue()).isEqualTo(3);
		assertThat(after.get("fromSeqNo").intValue()).isEqualTo(3);
		assertThat(before.get("items")).hasSize(3);
		assertThat(after.get("items")).hasSize(3);
		assertThat(before.get("items").get(0).get("itemId").longValue()).isEqualTo(103L);
		assertThat(after.get("items").get(0).get("placeRefId").longValue())
				.isEqualTo(EditFixtures.spot(6).placeRefId());
		assertThat(after.get("items").get(0).get("lat").doubleValue()).isEqualTo(EditFixtures.spot(6).point().lat());
		assertThat(after.get("items").get(0).get("addedVia").stringValue()).isEqualTo("REPLAN");
		assertThat(row.getBeforeSnapshot()).doesNotContain("비밀 메모").doesNotContain("35.847");
		assertThat(row.getAfterSnapshot()).doesNotContain("비밀 메모").doesNotContain("35.847");
	}

	// =====================================================================
	// 거절: 충돌 · 종료 · 소유권 (AC-RP-A5·A6·A10)
	// =====================================================================

	@Test
	@DisplayName("AC-RP-A5 지문이 다르면(읽은 뒤 다른 변경) 409 EDIT_CONFLICT 이고 DB 변경·edit_log·이벤트가 0 이다")
	void staleFingerprintIsConflict() {
		Journey journey = givenJourney(EditFixtures.scenario().completed(1, 2).build());
		EditCommit valid = frozenReplanCommit(baseOf(journey), List.of(ReplanReason.DELAY), null);
		EditCommit stale = new EditCommit("stale", EditType.REPLAN, valid.items(), valid.originTravelMin(),
				valid.originTravelEstimated(), valid.returnTravelMin(), valid.returnTravelEstimated(),
				valid.firstChangedIndex(), List.of(), valid.reasonCodes(), valid.reasonText(), null);

		assertThatThrownBy(() -> service.commit(JOURNEY_ID, stale)).isInstanceOfSatisfying(BusinessException.class,
				error -> {
					assertThat(error.errorCode()).isEqualTo(ErrorCode.EDIT_CONFLICT);
					assertThat(error.getMessage())
							.isEqualTo("다른 요청으로 일정이 먼저 변경되었습니다. 새로 불러온 뒤 다시 시도해 주세요.");
				});

		assertThat(sorted(journey)).extracting(JourneyItem::getItemId).containsExactly(101L, 102L, 103L, 104L, 105L);
		verify(journeyEditLogRepository, never()).save(any(JourneyEditLog.class));
		verifyNoInteractions(eventLogRepository, eventPublisher);
	}

	@Test
	@DisplayName("AC-RP-A5 읽은 뒤 다른 요청이 완료를 토글했어도 같은 재계획 commit 은 409 EDIT_CONFLICT 다(지문에 completed 포함)")
	void completionToggleBetweenReadAndWriteIsConflict() {
		Journey journey = givenJourney(EditFixtures.scenario().completed(1, 2).build());
		EditCommit commit = frozenReplanCommit(baseOf(journey), List.of(ReplanReason.DELAY), null);
		journey.findItem(103L).orElseThrow().markCompleted();

		assertBusiness(() -> service.commit(JOURNEY_ID, commit), ErrorCode.EDIT_CONFLICT);

		verify(journeyEditLogRepository, never()).save(any(JourneyEditLog.class));
		verifyNoInteractions(eventPublisher);
	}

	@Test
	@DisplayName("AC-RP-A6 종료된(COMPLETED) Journey 는 409 INVALID_STATUS_TRANSITION '종료된 여행은 수정할 수 없습니다.' 이고 아무것도 쓰지 않는다")
	void completedJourneyIsRejected() {
		Journey journey = givenJourney(EditFixtures.scenario().status(JourneyStatus.COMPLETED).completed(1, 2).build());
		EditCommit commit = frozenReplanCommit(baseOf(journey), List.of(ReplanReason.DELAY), null);

		assertThatThrownBy(() -> service.commit(JOURNEY_ID, commit)).isInstanceOfSatisfying(BusinessException.class,
				error -> {
					assertThat(error.errorCode()).isEqualTo(ErrorCode.INVALID_STATUS_TRANSITION);
					assertThat(error.getMessage()).isEqualTo("종료된 여행은 수정할 수 없습니다.");
				});

		verify(journeyEditLogRepository, never()).save(any(JourneyEditLog.class));
		verifyNoInteractions(eventLogRepository, eventPublisher);
	}

	@Test
	@DisplayName("AC-RP-A6 PLANNING·IN_PROGRESS 는 모두 허용된다(PLANNING 이면 완료 항목이 없어 전체 재계획)")
	void planningAndInProgressAreAccepted() {
		Journey planning = givenJourney(EditFixtures.scenario().status(JourneyStatus.PLANNING).build());
		assertThat(service.commit(JOURNEY_ID, fullReplanCommit(baseOf(planning), NEW_DEPARTURE)).status())
				.isEqualTo(JourneyStatus.PLANNING);

		Journey inProgress = givenJourney(EditFixtures.scenario().status(JourneyStatus.IN_PROGRESS)
				.completed(1, 2).build());
		assertThat(service.commit(JOURNEY_ID,
				frozenReplanCommit(baseOf(inProgress), List.of(ReplanReason.DELAY), null)).status())
				.isEqualTo(JourneyStatus.IN_PROGRESS);
	}

	@Test
	@DisplayName("AC-RP-A10 소유자가 NULL 이거나 남의 Journey 이면 403 FORBIDDEN 이고 아무것도 쓰지 않는다")
	void foreignOrOrphanJourneyIsForbidden() {
		Journey foreign = givenJourney(EditFixtures.scenario().owner("someone-else").completed(1, 2).build());
		EditCommit commit = frozenReplanCommit(baseOf(foreign), List.of(ReplanReason.DELAY), null);
		assertBusiness(() -> service.commit(JOURNEY_ID, commit), ErrorCode.FORBIDDEN);

		Journey orphan = givenJourney(EditFixtures.scenario().owner(null).completed(1, 2).build());
		EditCommit orphanCommit = frozenReplanCommit(baseOf(orphan), List.of(ReplanReason.DELAY), null);
		assertBusiness(() -> service.commit(JOURNEY_ID, orphanCommit), ErrorCode.FORBIDDEN);

		verify(journeyEditLogRepository, never()).save(any(JourneyEditLog.class));
		verifyNoInteractions(eventLogRepository, eventPublisher);
	}

	@Test
	@DisplayName("AC-RP-Y2 JourneyEditService 에 재계획 전용 save·update 메서드가 늘지 않았다(commit 한 곳을 재사용): public 메서드 이름 집합 불변")
	void publicSurfaceIsUnchanged() {
		List<String> publicMethods = Arrays.stream(JourneyEditService.class.getDeclaredMethods())
				.filter(method -> java.lang.reflect.Modifier.isPublic(method.getModifiers()))
				.map(Method::getName).sorted().toList();

		assertThat(publicMethods).containsExactly("commit", "complete", "loadEditable", "loadReadable",
				"uncomplete");
	}
}
