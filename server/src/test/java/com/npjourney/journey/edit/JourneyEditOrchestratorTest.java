package com.npjourney.journey.edit;

import static com.npjourney.journey.integration.EditFixtures.JOURNEY_ID;
import static com.npjourney.journey.integration.EditFixtures.SESSION_ID;
import static com.npjourney.journey.integration.EditFixtures.spot;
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

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.EditOperationType;
import com.npjourney.common.enums.EditType;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.RelaxationStage;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.EditCommit;
import com.npjourney.journey.dto.EditCommitItem;
import com.npjourney.journey.dto.JourneyEditBase;
import com.npjourney.journey.dto.JourneyEditOperationDto;
import com.npjourney.journey.dto.JourneyEditPreviewResponseDto;
import com.npjourney.journey.dto.JourneyEditRequestDto;
import com.npjourney.journey.dto.JourneyItemAddRequestDto;
import com.npjourney.journey.dto.JourneyItemReorderRequestDto;
import com.npjourney.journey.dto.JourneyItemReplaceRequestDto;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyLiveResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneyWeatherDto;
import com.npjourney.journey.dto.ReplacementCandidateResponseDto;
import com.npjourney.journey.integration.EditFixtures;
import com.npjourney.journey.integration.EditFixtures.EditScenario;
import com.npjourney.journey.integration.EditFixtures.Row;
import com.npjourney.journey.integration.EditFixtures.Spot;
import com.npjourney.journey.integration.ScriptablePlaceResolver;
import com.npjourney.journey.integration.ScriptableTravelTimeService;
import com.npjourney.journey.integration.ScriptableWeatherClient;
import com.npjourney.journey.service.JourneyEditService;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.WeatherForecastDto;
import com.npjourney.pipeline.engine.StayTimePolicy;
import com.npjourney.pipeline.engine.StayTimeProperties;
import com.npjourney.pipeline.orchestration.LogCapture;
import com.npjourney.pipeline.orchestration.OrchestrationFixtures;
import com.npjourney.pipeline.port.CandidateSearch;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.session.service.SessionConditionService;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * JourneyEditOrchestrator 흐름(AC-ED-P2·P3·P4, R7·R8·R13, K1~K4·K6, L2·L3·L7, V6 의 검증 순서). EditPlanner 는 실제이고
 * 서비스·세션 조회는 Mockito mock, 포트는 스크립트 가능한 스텁이다. 트랜잭션 경계는 통합 테스트가 본다.
 */
@DisplayName("JourneyEditOrchestrator (Spring 없음: 서비스 mock + 포트 스텁 + 실제 EditPlanner)")
class JourneyEditOrchestratorTest {

	private static final Instant NOW = Instant.parse("2026-10-17T02:30:00Z");

	private JourneyEditService journeyEditService;
	private JourneyService journeyService;
	private SessionConditionService sessionConditionService;
	private CountingCandidateSearch candidateSearch;
	private ScriptableWeatherClient weatherClient;
	private ScriptablePlaceResolver resolver;
	private ScriptableTravelTimeService travel;
	private JourneyEditOrchestrator orchestrator;

	/** 호출 횟수를 세고 지정한 후보 집합을 돌려주는 CandidateSearch 스텁. */
	private static final class CountingCandidateSearch implements CandidateSearch {

		private final AtomicInteger calls = new AtomicInteger();
		private final List<SessionCondition> seen = new ArrayList<>();
		private List<PlaceCandidateDto> candidates = List.of();

		void respondWith(List<PlaceCandidateDto> newCandidates) {
			this.candidates = List.copyOf(newCandidates);
		}

		int callCount() {
			return calls.get();
		}

		List<SessionCondition> seen() {
			return seen;
		}

		@Override
		public CandidateSetDto search(SessionCondition condition) {
			calls.incrementAndGet();
			seen.add(condition);
			return new CandidateSetDto(candidates, RelaxationStage.ALL_CONDITIONS, List.of());
		}
	}

	@BeforeEach
	void setUp() {
		journeyEditService = mock(JourneyEditService.class);
		journeyService = mock(JourneyService.class);
		sessionConditionService = mock(SessionConditionService.class);
		candidateSearch = new CountingCandidateSearch();
		weatherClient = new ScriptableWeatherClient();
		resolver = ScriptablePlaceResolver.withSpots();
		travel = ScriptableTravelTimeService.scenario();
		orchestrator = orchestratorAt(NOW);
	}

	private JourneyEditOrchestrator orchestratorAt(Instant now) {
		EditPlanner planner = new EditPlanner(resolver, travel, new StayTimePolicy(StayTimeProperties.defaults()));
		return new JourneyEditOrchestrator(journeyEditService, journeyService, planner, sessionConditionService,
				candidateSearch, weatherClient, Clock.fixed(now, ZoneOffset.UTC));
	}

	// ---- 도우미 ----

	private static JourneyEditOperationDto remove(long itemId) {
		return new JourneyEditOperationDto(EditOperationType.REMOVE, itemId, null, null, null);
	}

	private static JourneyEditOperationDto replace(long itemId, Spot with) {
		return new JourneyEditOperationDto(EditOperationType.REPLACE, itemId, null,
				new JourneyItemReplaceRequestDto(with.placeType(), with.placeRefId()), null);
	}

	private static JourneyEditOperationDto reorder(Long... ids) {
		return new JourneyEditOperationDto(EditOperationType.REORDER, null, null, null,
				new JourneyItemReorderRequestDto(Arrays.asList(ids)));
	}

	private static JourneyEditOperationDto add(Spot spot, int afterSeqNo) {
		return new JourneyEditOperationDto(EditOperationType.ADD, null,
				new JourneyItemAddRequestDto(spot.placeType(), spot.placeRefId(), afterSeqNo), null, null);
	}

	private static JourneyEditRequestDto request(JourneyEditOperationDto... operations) {
		return new JourneyEditRequestDto(Arrays.asList(operations));
	}

	private JourneyEditBase givenEditable(EditScenario scenario) {
		JourneyEditBase base = scenario.base();
		given(journeyEditService.loadEditable(JOURNEY_ID)).willReturn(base);
		given(journeyEditService.loadReadable(JOURNEY_ID)).willReturn(base);
		return base;
	}

	private void givenSession(SessionCondition session) {
		given(sessionConditionService.getOwnedSession(SESSION_ID)).willReturn(session);
	}

	private static SessionCondition sessionEndingAt(LocalTime end) {
		return OrchestrationFixtures.session().times(LocalTime.of(8, 0), end).build();
	}

	private static PlaceCandidateDto candidate(long refId, PlaceType type, PlaceCategory category, double score) {
		Spot template = EditFixtures.spot(6);
		return new PlaceCandidateDto(type, refId, "후보-" + refId, category, template.point(), DataSource.PLAN_B_PUBLIC,
				"https://example.test/" + refId, 30, null, null, null, score);
	}

	private static List<Long> refIdsOf(List<ReplacementCandidateResponseDto> list) {
		return list.stream().map(ReplacementCandidateResponseDto::placeRefId).toList();
	}

	// ---- V6: 형상 검증이 조회보다 먼저 ----

	@Test
	@DisplayName("AC-ED-V6 형상이 잘못된 요청은 Journey 를 읽기 전에 400 으로 거절한다(previewEdit·applyEdit)")
	void shapeIsValidatedBeforeAnyLoad() {
		JourneyEditRequestDto broken = request(new JourneyEditOperationDto(EditOperationType.REMOVE, null, null,
				null, null));

		assertThatThrownBy(() -> orchestrator.previewEdit(JOURNEY_ID, broken))
				.isInstanceOfSatisfying(BusinessException.class,
						error -> assertThat(error.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST));
		assertThatThrownBy(() -> orchestrator.applyEdit(JOURNEY_ID, broken))
				.isInstanceOfSatisfying(BusinessException.class,
						error -> assertThat(error.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST));

		verifyNoInteractions(journeyEditService, journeyService, sessionConditionService);
		assertThat(travel.callCount()).isZero();
		assertThat(resolver.callCount()).isZero();
	}

	// ---- 미리보기 ----

	@Test
	@DisplayName("AC-ED-P3·P7 previewEdit(REMOVE 3번): items 는 변경 후 일정(유지 항목의 itemId·이유 보존), before 는 저장 값, after·delta·alternatives 가 채워진다")
	void previewBuildsResponseFromPlan() {
		EditScenario scenario = EditFixtures.scenario().build();
		givenEditable(scenario);
		givenSession(sessionEndingAt(LocalTime.of(18, 0)));
		EditScenario result = EditFixtures.scenario().spots(1, 2, 4, 5).build();

		JourneyEditPreviewResponseDto response = orchestrator.previewEdit(JOURNEY_ID, request(remove(103L)));

		assertThat(response.items()).hasSize(4);
		for (int index = 0; index < 4; index++) {
			JourneyItemResponseDto item = response.items().get(index);
			Row expected = result.row(index + 1);
			assertThat(item.seqNo()).isEqualTo(index + 1);
			assertThat(item.placeRefId()).isEqualTo(expected.spot().placeRefId());
			assertThat(item.arrivalTime().toInstant()).isEqualTo(expected.arrival().toInstant());
			assertThat(item.departureTime().toInstant()).isEqualTo(expected.departure().toInstant());
			assertThat(item.durationMin()).isEqualTo(expected.stayMin());
			assertThat(item.travelTimeToNextMin()).isEqualTo(expected.travelToNextMin());
			assertThat(item.travelEstimated()).isEqualTo(expected.travelEstimated());
			assertThat(item.completed()).isFalse();
			assertThat(item.recommendReason()).isEqualTo(expected.reason());
			assertThat(item.addedVia()).isEqualTo(AddedVia.INITIAL);
			assertThat(item.arrivalTime().getOffset()).isEqualTo(ZoneOffset.ofHours(9));
		}
		assertThat(response.items()).extracting(JourneyItemResponseDto::itemId).containsExactly(101L, 102L, 104L, 105L);
		assertThat(response.before()).isEqualTo(scenario.response().timing());
		assertThat(response.after().returnArrivalTime().toInstant()).isEqualTo(result.returnArrival().toInstant());
		assertThat(response.deltaReturnMin()).isEqualTo(
				(int) java.time.Duration.between(scenario.returnArrival(), result.returnArrival()).toMinutes());
		assertThat(response.overAvailableTime()).isFalse();
		assertThat(response.alternatives()).isEmpty();
	}

	@Test
	@DisplayName("AC-ED-P7 새로 추가·교체된 항목은 itemId=null·recommendReason=null·completed=false 이고 addedVia 는 LOCAL_ADD·EDIT 다")
	void previewMarksNewItems() {
		givenEditable(EditFixtures.scenario().build());
		givenSession(sessionEndingAt(LocalTime.of(18, 0)));

		JourneyEditPreviewResponseDto response = orchestrator.previewEdit(JOURNEY_ID,
				request(replace(102L, spot(6)), add(spot(7), 5)));

		JourneyItemResponseDto replaced = response.items().get(1);
		JourneyItemResponseDto added = response.items().get(5);
		assertThat(replaced.itemId()).isNull();
		assertThat(replaced.recommendReason()).isNull();
		assertThat(replaced.completed()).isFalse();
		assertThat(replaced.addedVia()).isEqualTo(AddedVia.EDIT);
		assertThat(replaced.placeRefId()).isEqualTo(spot(6).placeRefId());
		assertThat(added.itemId()).isNull();
		assertThat(added.recommendReason()).isNull();
		assertThat(added.addedVia()).isEqualTo(AddedVia.LOCAL_ADD);
		assertThat(response.items().get(0).itemId()).isEqualTo(101L);
		assertThat(response.items().get(0).recommendReason()).isEqualTo(EditFixtures.spot(1).reasonText());
	}

	@Test
	@DisplayName("AC-ED-P2 previewEdit 은 commit·쓰기 서비스·JourneyService 를 호출하지 않는다(읽기 1회만)")
	void previewNeverWrites() {
		givenEditable(EditFixtures.scenario().build());
		givenSession(sessionEndingAt(LocalTime.of(18, 0)));

		orchestrator.previewEdit(JOURNEY_ID, request(remove(103L)));

		verify(journeyEditService, times(1)).loadEditable(JOURNEY_ID);
		verify(journeyEditService, never()).commit(any(), any());
		verify(journeyEditService, never()).complete(any(), any());
		verify(journeyEditService, never()).uncomplete(any(), any());
		verifyNoInteractions(journeyService);
	}

	@Test
	@DisplayName("AC-ED-P4 같은 입력으로 미리보기를 두 번 호출하면 응답이 equals 이다")
	void previewIsDeterministic() {
		givenEditable(EditFixtures.scenario().restMin(10).build());
		givenSession(sessionEndingAt(LocalTime.of(18, 0)));
		JourneyEditRequestDto request = request(remove(103L), add(spot(6), 3));

		JourneyEditPreviewResponseDto first = orchestrator.previewEdit(JOURNEY_ID, request);
		JourneyEditPreviewResponseDto second = orchestrator.previewEdit(JOURNEY_ID, request);

		assertThat(second).isEqualTo(first);
	}

	@Test
	@DisplayName("AC-ED-R13 sessionId 가 null 이면 세션을 조회하지 않고 200(가용 종료 18:00)으로 계산한다")
	void previewWithoutSession() {
		givenEditable(EditFixtures.scenario().session(null).build());

		JourneyEditPreviewResponseDto response = orchestrator.previewEdit(JOURNEY_ID, request(remove(103L)));

		verifyNoInteractions(sessionConditionService);
		assertThat(response.items()).hasSize(4);
		assertThat(response.overAvailableTime()).isFalse();
	}

	@Test
	@DisplayName("AC-ED-R13 세션이 삭제돼 SESSION_NOT_FOUND 여도 세션 없음으로 처리하고 오류로 만들지 않는다")
	void previewTreatsSessionNotFoundAsNoSession() {
		givenEditable(EditFixtures.scenario().build());
		given(sessionConditionService.getOwnedSession(SESSION_ID))
				.willThrow(new BusinessException(ErrorCode.SESSION_NOT_FOUND));

		JourneyEditPreviewResponseDto response = orchestrator.previewEdit(JOURNEY_ID, request(remove(103L)));

		assertThat(response.items()).hasSize(4);
	}

	// ---- R7: alternatives ----

	@Test
	@DisplayName("AC-ED-R7 초과이고 ADD 가 있으면 그 카테고리 후보를 score↓·placeType·placeRefId 순 최대 4곳, 변경 후 일정의 장소는 제외한다")
	void alternativesForOverAvailable() {
		givenEditable(EditFixtures.scenario().build());
		givenSession(sessionEndingAt(LocalTime.of(10, 0)));
		candidateSearch.respondWith(List.of(
				candidate(930_005L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.40),
				candidate(930_003L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.70),
				candidate(930_002L, PlaceType.PARK_COURSE, PlaceCategory.SIGHTSEEING, 0.70),
				candidate(930_001L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.90),
				candidate(930_004L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.50),
				spot(3).candidate(0.99),
				candidate(940_001L, PlaceType.LOCAL_POI, PlaceCategory.FOOD, 0.95)));

		JourneyEditPreviewResponseDto response = orchestrator.previewEdit(JOURNEY_ID, request(add(spot(6), 5)));

		assertThat(response.overAvailableTime()).isTrue();
		assertThat(refIdsOf(response.alternatives())).containsExactly(930_001L, 930_003L, 930_002L, 930_004L);
		ReplacementCandidateResponseDto first = response.alternatives().get(0);
		assertThat(first.placeType()).isEqualTo(PlaceType.LOCAL_POI);
		assertThat(first.placeName()).isEqualTo("후보-930001");
		assertThat(first.category()).isEqualTo(PlaceCategory.SIGHTSEEING);
		assertThat(first.lat()).isEqualTo(spot(6).point().lat());
		assertThat(first.lng()).isEqualTo(spot(6).point().lng());
		assertThat(first.source()).isEqualTo(DataSource.PLAN_B_PUBLIC);
		assertThat(first.sourceUrl()).isEqualTo("https://example.test/930001");
		assertThat(candidateSearch.callCount()).as("검색은 한 번만 호출한다").isEqualTo(1);
	}

	@Test
	@DisplayName("AC-ED-R7 REPLACE·ADD 의 카테고리를 연산 순서대로 고르고 합쳐서 최대 4곳, 같은 장소는 한 번이다")
	void alternativesAcrossCategories() {
		givenEditable(EditFixtures.scenario().build());
		givenSession(sessionEndingAt(LocalTime.of(10, 0)));
		candidateSearch.respondWith(List.of(
				candidate(930_001L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.90),
				candidate(930_002L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.80),
				candidate(930_003L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.70),
				candidate(940_001L, PlaceType.LOCAL_POI, PlaceCategory.FOOD, 0.90),
				candidate(940_002L, PlaceType.LOCAL_POI, PlaceCategory.FOOD, 0.80),
				candidate(930_001L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.90)));

		JourneyEditPreviewResponseDto response = orchestrator.previewEdit(JOURNEY_ID,
				request(replace(102L, spot(6)), add(spot(7), 5)));

		assertThat(refIdsOf(response.alternatives())).containsExactly(930_001L, 930_002L, 930_003L, 940_001L);
		assertThat(refIdsOf(response.alternatives())).doesNotHaveDuplicates();
	}

	@Test
	@DisplayName("AC-ED-R7 초과가 아니면 alternatives 는 [] 이고 CandidateSearch 를 호출하지 않는다")
	void noAlternativesWithinAvailableTime() {
		givenEditable(EditFixtures.scenario().build());
		givenSession(sessionEndingAt(LocalTime.of(23, 0)));
		candidateSearch.respondWith(List.of(candidate(930_001L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.9)));

		JourneyEditPreviewResponseDto response = orchestrator.previewEdit(JOURNEY_ID, request(add(spot(6), 5)));

		assertThat(response.overAvailableTime()).isFalse();
		assertThat(response.alternatives()).isEmpty();
		assertThat(candidateSearch.callCount()).isZero();
	}

	@Test
	@DisplayName("AC-ED-R7 ADD·REPLACE 없이(REORDER 로) 초과여도 alternatives 는 []")
	void noAlternativesWithoutAddOrReplace() {
		givenEditable(EditFixtures.scenario().build());
		givenSession(sessionEndingAt(LocalTime.of(8, 30)));
		candidateSearch.respondWith(List.of(candidate(930_001L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.9)));

		JourneyEditPreviewResponseDto response = orchestrator.previewEdit(JOURNEY_ID,
				request(reorder(105L, 104L, 103L, 102L, 101L)));

		assertThat(response.overAvailableTime()).isTrue();
		assertThat(response.alternatives()).isEmpty();
	}

	@Test
	@DisplayName("AC-ED-R7 초과이지만 세션이 없으면(검색 입력 없음) alternatives 는 [] 이다")
	void noAlternativesWithoutSession() {
		EditScenario late = EditFixtures.scenario().session(null).departure(
				java.time.OffsetDateTime.of(EditFixtures.DATE, LocalTime.of(14, 0), EditFixtures.KST)).build();
		givenEditable(late);

		JourneyEditPreviewResponseDto response = orchestrator.previewEdit(JOURNEY_ID, request(add(spot(6), 5)));

		assertThat(response.overAvailableTime()).isTrue();
		assertThat(response.alternatives()).isEmpty();
		assertThat(candidateSearch.callCount()).isZero();
	}

	// ---- 적용 ----

	@Test
	@DisplayName("AC-ED-A1·P3 applyEdit: 읽기 → 계산 → commit 1회, EditCommit 이 계산 결과와 같고 응답은 commit 의 반환값이다")
	void applyCommitsPlanAndReturnsCommitResult() {
		EditScenario scenario = EditFixtures.scenario().restMin(10).build();
		JourneyEditBase base = givenEditable(scenario);
		givenSession(sessionEndingAt(LocalTime.of(18, 0)));
		JourneyResponseDto committed = scenario.response();
		given(journeyEditService.commit(eq(JOURNEY_ID), any(EditCommit.class))).willReturn(committed);
		EditScenario result = EditFixtures.scenario().spots(1, 6, 3, 5, 7).restMin(10).build();

		JourneyResponseDto response = orchestrator.applyEdit(JOURNEY_ID,
				request(replace(102L, spot(6)), remove(104L), add(spot(7), 4)));

		assertThat(response).isSameAs(committed);
		org.mockito.ArgumentCaptor<EditCommit> captor = org.mockito.ArgumentCaptor.forClass(EditCommit.class);
		verify(journeyEditService, times(1)).commit(eq(JOURNEY_ID), captor.capture());
		EditCommit commit = captor.getValue();
		assertThat(commit.baseFingerprint()).isEqualTo(base.fingerprint());
		assertThat(commit.editType()).isEqualTo(EditType.MANUAL_EDIT);
		assertThat(commit.removedByRemoveOp()).containsExactly(104L);
		assertThat(commit.items()).hasSize(5);
		assertThat(commit.items()).extracting(EditCommitItem::keptItemId)
				.containsExactly(101L, null, 103L, 105L, null);
		assertThat(commit.items()).extracting(EditCommitItem::addedVia).containsExactly(AddedVia.INITIAL,
				AddedVia.EDIT, AddedVia.INITIAL, AddedVia.INITIAL, AddedVia.LOCAL_ADD);
		for (int index = 0; index < 5; index++) {
			EditCommitItem item = commit.items().get(index);
			Row expected = result.row(index + 1);
			assertThat(item.placeRefId()).isEqualTo(expected.spot().placeRefId());
			assertThat(item.placeName()).isEqualTo(expected.spot().name());
			assertThat(item.arrivalTime().toInstant()).isEqualTo(expected.arrival().toInstant());
			assertThat(item.departureTime().toInstant()).isEqualTo(expected.departure().toInstant());
			assertThat(item.durationMin()).isEqualTo(expected.stayMin());
			assertThat(item.travelTimeToNextMin()).isEqualTo(expected.travelToNextMin());
			assertThat(item.travelEstimated()).isEqualTo(expected.travelEstimated());
		}
		assertThat(commit.originTravelMin()).isEqualTo(result.originTravelMin());
		assertThat(commit.returnTravelMin()).isEqualTo(result.returnTravelMin());
		assertThat(commit.returnTravelEstimated()).isEqualTo(result.returnTravelEstimated());
		assertThat(commit.firstChangedIndex()).isEqualTo(1);
	}

	@Test
	@DisplayName("AC-ED-P3 같은 요청의 미리보기 items 와 commit items 는 (seqNo·장소·시각·체류·이동)이 같다")
	void previewAndApplyShareTheSameComputation() {
		EditScenario scenario = EditFixtures.scenario().restMin(20).completed(1).build();
		givenEditable(scenario);
		givenSession(sessionEndingAt(LocalTime.of(18, 0)));
		given(journeyEditService.commit(eq(JOURNEY_ID), any(EditCommit.class))).willReturn(scenario.response());
		JourneyEditRequestDto request = request(remove(103L), add(spot(6), 2));

		JourneyEditPreviewResponseDto preview = orchestrator.previewEdit(JOURNEY_ID, request);
		orchestrator.applyEdit(JOURNEY_ID, request);

		org.mockito.ArgumentCaptor<EditCommit> captor = org.mockito.ArgumentCaptor.forClass(EditCommit.class);
		verify(journeyEditService).commit(eq(JOURNEY_ID), captor.capture());
		EditCommit commit = captor.getValue();
		assertThat(commit.items()).hasSize(preview.items().size());
		for (int index = 0; index < commit.items().size(); index++) {
			EditCommitItem committed = commit.items().get(index);
			JourneyItemResponseDto previewed = preview.items().get(index);
			assertThat(committed.placeRefId()).isEqualTo(previewed.placeRefId());
			assertThat(committed.arrivalTime().toInstant()).isEqualTo(previewed.arrivalTime().toInstant());
			assertThat(committed.departureTime().toInstant()).isEqualTo(previewed.departureTime().toInstant());
			assertThat(committed.durationMin()).isEqualTo(previewed.durationMin());
			assertThat(committed.travelTimeToNextMin()).isEqualTo(previewed.travelTimeToNextMin());
			assertThat(committed.keptItemId()).isEqualTo(previewed.itemId());
		}
		assertThat(commit.returnTravelMin()).isEqualTo(preview.after().returnTravelMin());
		assertThat(commit.originTravelMin()).isEqualTo(preview.after().originTravelMin());
	}

	@Test
	@DisplayName("AC-ED-R8 마감을 넘기는 편집도 commit 까지 간다(경고만, 거절하지 않는다)")
	void applyCommitsEvenWhenOverAvailableTime() {
		EditScenario scenario = EditFixtures.scenario().build();
		givenEditable(scenario);
		givenSession(sessionEndingAt(LocalTime.of(10, 0)));
		given(journeyEditService.commit(eq(JOURNEY_ID), any(EditCommit.class))).willReturn(scenario.response());

		orchestrator.applyEdit(JOURNEY_ID, request(add(spot(6), 5)));

		verify(journeyEditService, times(1)).commit(eq(JOURNEY_ID), any(EditCommit.class));
	}

	@Test
	@DisplayName("AC-ED-A12 변경 없는 요청도 commit 을 호출한다(편집 이력 1행을 남기기 위해, 항목은 그대로)")
	void applyUnchangedStillCommits() {
		EditScenario scenario = EditFixtures.scenario().build();
		givenEditable(scenario);
		given(journeyEditService.commit(eq(JOURNEY_ID), any(EditCommit.class))).willReturn(scenario.response());

		orchestrator.applyEdit(JOURNEY_ID, request(reorder(101L, 102L, 103L, 104L, 105L)));

		org.mockito.ArgumentCaptor<EditCommit> captor = org.mockito.ArgumentCaptor.forClass(EditCommit.class);
		verify(journeyEditService).commit(eq(JOURNEY_ID), captor.capture());
		assertThat(captor.getValue().items()).extracting(EditCommitItem::keptItemId)
				.containsExactly(101L, 102L, 103L, 104L, 105L);
		assertThat(captor.getValue().firstChangedIndex()).isEqualTo(5);
		assertThat(travel.callCount()).isZero();
	}

	@Test
	@DisplayName("AC-ED-R12 이동시간 502·계산 규칙 400 이면 commit 을 호출하지 않는다(DB 불변)")
	void applyDoesNotCommitWhenPlanningFails() {
		EditScenario scenario = EditFixtures.scenario().build();
		givenEditable(scenario);
		travel.failWith(new BusinessException(ErrorCode.ROUTE_CALL_FAILED));

		assertThatThrownBy(() -> orchestrator.applyEdit(JOURNEY_ID, request(remove(103L))))
				.isInstanceOfSatisfying(BusinessException.class,
						error -> assertThat(error.errorCode()).isEqualTo(ErrorCode.ROUTE_CALL_FAILED));
		assertThatThrownBy(() -> orchestrator.applyEdit(JOURNEY_ID,
				request(remove(101L), remove(102L), remove(103L), remove(104L), remove(105L))))
				.isInstanceOfSatisfying(BusinessException.class,
						error -> assertThat(error.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST));

		verify(journeyEditService, never()).commit(any(), any());
	}

	@Test
	@DisplayName("applyEdit 가 loadEditable 단계에서 받은 404·403·409 는 그대로 전파되고 계산·commit 을 하지 않는다")
	void applyPropagatesLoadFailures() {
		for (ErrorCode code : List.of(ErrorCode.JOURNEY_NOT_FOUND, ErrorCode.FORBIDDEN,
				ErrorCode.INVALID_STATUS_TRANSITION)) {
			doThrow(new BusinessException(code)).when(journeyEditService).loadEditable(JOURNEY_ID);

			assertThatThrownBy(() -> orchestrator.applyEdit(JOURNEY_ID, request(remove(103L))))
					.isInstanceOfSatisfying(BusinessException.class,
							error -> assertThat(error.errorCode()).isEqualTo(code));
		}

		verify(journeyEditService, never()).commit(any(), any());
		assertThat(travel.callCount()).isZero();
		assertThat(resolver.callCount()).isZero();
	}

	// ---- EDT-03 ----

	@Test
	@DisplayName("AC-ED-K1·K3 같은 카테고리만, 일정에 있는 장소(대상 자신 포함)는 제외하고 score↓·placeType·placeRefId 순 4곳, 응답은 8필드다")
	void candidatesForItem() {
		givenEditable(EditFixtures.scenario().build());
		givenSession(sessionEndingAt(LocalTime.of(18, 0)));
		candidateSearch.respondWith(List.of(
				spot(3).candidate(0.99),
				spot(4).candidate(0.98),
				candidate(930_005L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.40),
				candidate(930_003L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.70),
				candidate(930_002L, PlaceType.PARK_COURSE, PlaceCategory.SIGHTSEEING, 0.70),
				candidate(930_001L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.90),
				candidate(930_004L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.50),
				candidate(940_001L, PlaceType.LOCAL_POI, PlaceCategory.FOOD, 0.99),
				candidate(940_002L, PlaceType.LOCAL_POI, PlaceCategory.TRAIL, 0.99)));

		List<ReplacementCandidateResponseDto> result = orchestrator.findReplacementCandidates(JOURNEY_ID, 103L);

		assertThat(refIdsOf(result)).containsExactly(930_001L, 930_003L, 930_002L, 930_004L);
		assertThat(result).allMatch(item -> item.category() == PlaceCategory.SIGHTSEEING);
		assertThat(candidateSearch.callCount()).isEqualTo(1);
		verify(journeyEditService).loadReadable(JOURNEY_ID);
		verify(journeyEditService, never()).loadEditable(any());
	}

	@Test
	@DisplayName("AC-ED-K2 후보가 3·2·1·0곳이면 있는 만큼, 0곳이면 빈 목록이다")
	void candidatesFewerThanFour() {
		givenEditable(EditFixtures.scenario().build());
		givenSession(sessionEndingAt(LocalTime.of(18, 0)));
		List<PlaceCandidateDto> pool = List.of(
				candidate(930_001L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.9),
				candidate(930_002L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.8),
				candidate(930_003L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.7));

		for (int size = 3; size >= 0; size--) {
			candidateSearch.respondWith(pool.subList(0, size));
			assertThat(orchestrator.findReplacementCandidates(JOURNEY_ID, 103L)).hasSize(size);
		}
	}

	@Test
	@DisplayName("AC-ED-K4 반환 순서를 섞어도·두 번 호출해도 결과가 같다(포트 순서에 의존하지 않는다)")
	void candidatesAreDeterministic() {
		givenEditable(EditFixtures.scenario().build());
		givenSession(sessionEndingAt(LocalTime.of(18, 0)));
		List<PlaceCandidateDto> pool = new ArrayList<>(List.of(
				candidate(930_001L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.9),
				candidate(930_002L, PlaceType.PARK_COURSE, PlaceCategory.SIGHTSEEING, 0.7),
				candidate(930_003L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.7),
				candidate(930_004L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.7),
				candidate(930_005L, PlaceType.LOCAL_POI, PlaceCategory.SIGHTSEEING, 0.5)));
		candidateSearch.respondWith(pool);
		List<ReplacementCandidateResponseDto> first = orchestrator.findReplacementCandidates(JOURNEY_ID, 103L);
		Collections.reverse(pool);
		candidateSearch.respondWith(pool);

		List<ReplacementCandidateResponseDto> second = orchestrator.findReplacementCandidates(JOURNEY_ID, 103L);

		assertThat(second).isEqualTo(first);
		assertThat(refIdsOf(first)).containsExactly(930_001L, 930_003L, 930_004L, 930_002L);
	}

	@Test
	@DisplayName("AC-ED-K5 이 Journey 에 없는 itemId 는 404 JOURNEY_ITEM_NOT_FOUND 이고 세션 조회·검색을 하지 않는다")
	void unknownItemIsNotFound() {
		givenEditable(EditFixtures.scenario().build());

		assertThatThrownBy(() -> orchestrator.findReplacementCandidates(JOURNEY_ID, 999L))
				.isInstanceOfSatisfying(BusinessException.class,
						error -> assertThat(error.errorCode()).isEqualTo(ErrorCode.JOURNEY_ITEM_NOT_FOUND));

		assertThat(candidateSearch.callCount()).isZero();
		verifyNoInteractions(sessionConditionService);
	}

	@Test
	@DisplayName("AC-ED-K6 세션이 없으면(sessionId null·SESSION_NOT_FOUND) [] 이고 CandidateSearch 를 호출하지 않는다")
	void candidatesWithoutSession() {
		givenEditable(EditFixtures.scenario().session(null).build());

		assertThat(orchestrator.findReplacementCandidates(JOURNEY_ID, 103L)).isEmpty();

		givenEditable(EditFixtures.scenario().build());
		given(sessionConditionService.getOwnedSession(SESSION_ID))
				.willThrow(new BusinessException(ErrorCode.SESSION_NOT_FOUND));
		assertThat(orchestrator.findReplacementCandidates(JOURNEY_ID, 103L)).isEmpty();
		assertThat(candidateSearch.callCount()).isZero();
	}

	@Test
	@DisplayName("AC-ED-K7 대체 후보 조회는 쓰기 서비스를 호출하지 않는다(읽기 전용)")
	void candidatesAreReadOnly() {
		givenEditable(EditFixtures.scenario().build());
		givenSession(sessionEndingAt(LocalTime.of(18, 0)));

		orchestrator.findReplacementCandidates(JOURNEY_ID, 103L);

		verify(journeyEditService, never()).commit(any(), any());
		verify(journeyEditService, never()).complete(any(), any());
		verifyNoInteractions(journeyService);
	}

	// ---- JRN-06 ----

	/** 항목 도착·출발: 1번 08:15~09:45 이후 이동·휴식 포함(EditFixtures 시나리오). now 는 UTC Instant. */
	private JourneyResponseDto givenLiveJourney(EditScenario scenario) {
		JourneyResponseDto journey = scenario.response();
		given(journeyService.get(JOURNEY_ID)).willReturn(journey);
		return journey;
	}

	@Test
	@DisplayName("AC-ED-L1·L7 주입된 Clock 으로 current·next 를 판정한다(Clock.fixed 를 옮기면 판정이 바뀐다)")
	void liveUsesInjectedClock() {
		EditScenario scenario = EditFixtures.scenario().build();
		givenLiveJourney(scenario);
		Row second = scenario.row(2);
		Instant duringSecond = second.arrival().plusMinutes(5).toInstant();
		Instant beforeFirst = scenario.departure().toInstant();

		JourneyLiveResponseDto during = orchestratorAt(duringSecond).live(JOURNEY_ID);
		JourneyLiveResponseDto before = orchestratorAt(beforeFirst).live(JOURNEY_ID);

		assertThat(during.currentItem().itemId()).isEqualTo(102L);
		assertThat(during.nextItem().itemId()).isEqualTo(103L);
		assertThat(before.currentItem()).isNull();
		assertThat(before.nextItem().itemId()).isEqualTo(101L);
	}

	@Test
	@DisplayName("AC-ED-L4 journey 는 JourneyService.get 의 응답 그대로이고 4개 값은 항상 존재한다(마지막 출발 이후 current·next=null)")
	void liveReturnsJourneyAsIs() {
		EditScenario scenario = EditFixtures.scenario().build();
		JourneyResponseDto journey = givenLiveJourney(scenario);
		Instant afterEnd = scenario.returnArrival().plusHours(2).toInstant();

		JourneyLiveResponseDto live = orchestratorAt(afterEnd).live(JOURNEY_ID);

		assertThat(live.journey()).isEqualTo(journey);
		assertThat(live.currentItem()).isNull();
		assertThat(live.nextItem()).isNull();
		verify(journeyService, times(1)).get(JOURNEY_ID);
		verifyNoInteractions(journeyEditService);
	}

	@Test
	@DisplayName("AC-ED-L2 날씨: 값이 있으면 {condition, temperatureCelsius}, empty·RuntimeException 이면 weather=null 이고 journey·current·next 는 그대로다")
	void liveWeatherVariants() {
		EditScenario scenario = EditFixtures.scenario().build();
		givenLiveJourney(scenario);
		Instant duringSecond = scenario.row(2).arrival().plusMinutes(5).toInstant();
		JourneyEditOrchestrator live = orchestratorAt(duringSecond);

		weatherClient.respondWith(new WeatherForecastDto(WeatherForecastDto.WeatherCondition.RAIN, 14));
		JourneyLiveResponseDto withWeather = live.live(JOURNEY_ID);
		weatherClient.respondWith(null);
		JourneyLiveResponseDto empty = live.live(JOURNEY_ID);
		weatherClient.failWith(new IllegalStateException("기상청-비밀-5d1c"));
		JourneyLiveResponseDto failed = live.live(JOURNEY_ID);

		assertThat(withWeather.weather())
				.isEqualTo(new JourneyWeatherDto(JourneyWeatherDto.WeatherCondition.RAIN, 14));
		assertThat(empty.weather()).isNull();
		assertThat(failed.weather()).isNull();
		assertThat(empty.journey()).isEqualTo(withWeather.journey());
		assertThat(failed.currentItem()).isEqualTo(withWeather.currentItem());
		assertThat(failed.nextItem()).isEqualTo(withWeather.nextItem());
	}

	@Test
	@DisplayName("AC-ED-L2 날씨 condition 4종이 이름으로 대응한다(CLEAR·CLOUDY·RAIN·SNOW)")
	void liveMapsEveryWeatherCondition() {
		EditScenario scenario = EditFixtures.scenario().build();
		givenLiveJourney(scenario);
		JourneyEditOrchestrator live = orchestratorAt(scenario.departure().toInstant());

		for (WeatherForecastDto.WeatherCondition condition : WeatherForecastDto.WeatherCondition.values()) {
			weatherClient.respondWith(new WeatherForecastDto(condition, null));

			JourneyWeatherDto weather = live.live(JOURNEY_ID).weather();

			assertThat(weather.condition().name()).isEqualTo(condition.name());
			assertThat(weather.temperatureCelsius()).isNull();
		}
	}

	@Test
	@DisplayName("AC-ED-L2 날씨 실패는 WARN 한 줄이고 예외 메시지·좌표·journeyId 외 식별 값을 로그에 남기지 않는다")
	void liveWeatherFailureLogsWithoutSecrets() {
		EditScenario scenario = EditFixtures.scenario().build();
		givenLiveJourney(scenario);
		weatherClient.failWith(new IllegalStateException("기상청-비밀-5d1c lat=35.847"));

		try (LogCapture capture = LogCapture.root()) {
			orchestratorAt(scenario.departure().toInstant()).live(JOURNEY_ID);

			List<ILoggingEvent> warnings = capture.events().stream()
					.filter(e -> e.getLevel() == Level.WARN
							&& e.getFormattedMessage().contains("journey.live.weather_failed"))
					.toList();
			assertThat(warnings).hasSize(1);
			assertThat(warnings.get(0).getFormattedMessage()).contains("journey.live.weather_failed")
					.contains(JOURNEY_ID.toString());
			for (String text : capture.fullTexts()) {
				assertThat(text).doesNotContain("기상청-비밀-5d1c").doesNotContain("35.847")
						.doesNotContain(EditFixtures.OWNER_ID);
			}
		}
	}

	@Test
	@DisplayName("AC-ED-L3 날씨 좌표는 current ?? next ?? 출발지다")
	void liveWeatherCoordinates() {
		EditScenario scenario = EditFixtures.scenario().build();
		givenLiveJourney(scenario);

		orchestratorAt(scenario.row(2).arrival().plusMinutes(5).toInstant()).live(JOURNEY_ID);
		orchestratorAt(scenario.departure().toInstant()).live(JOURNEY_ID);
		orchestratorAt(scenario.returnArrival().plusHours(1).toInstant()).live(JOURNEY_ID);

		assertThat(weatherClient.calls()).hasSize(3);
		assertThat(weatherClient.calls().get(0).lat()).as("current").isEqualTo(spot(2).point().lat());
		assertThat(weatherClient.calls().get(0).lng()).isEqualTo(spot(2).point().lng());
		assertThat(weatherClient.calls().get(1).lat()).as("next").isEqualTo(spot(1).point().lat());
		assertThat(weatherClient.calls().get(2).lat()).as("출발지").isEqualTo(EditFixtures.ORIGIN.lat());
		assertThat(weatherClient.calls().get(2).lng()).isEqualTo(EditFixtures.ORIGIN.lng());
	}

	@Test
	@DisplayName("AC-ED-L3 current·next·출발지가 모두 없으면 날씨 포트를 호출하지 않고 weather=null 이다")
	void liveWithoutAnyCoordinateSkipsWeather() {
		EditScenario scenario = EditFixtures.scenario().build();
		JourneyResponseDto withoutOrigin = scenario.response();
		JourneyResponseDto stripped = new JourneyResponseDto(withoutOrigin.journeyId(), withoutOrigin.title(),
				withoutOrigin.region(), withoutOrigin.status(), withoutOrigin.durationType(),
				withoutOrigin.transport(), withoutOrigin.startDate(), withoutOrigin.items(), null,
				withoutOrigin.timing(), withoutOrigin.segments(), withoutOrigin.routeEstimated(),
				withoutOrigin.reasonStatus(), withoutOrigin.memo(), withoutOrigin.mapRoute(),
				withoutOrigin.createdAt(), withoutOrigin.updatedAt());
		given(journeyService.get(JOURNEY_ID)).willReturn(stripped);
		weatherClient.respondWith(new WeatherForecastDto(WeatherForecastDto.WeatherCondition.CLEAR, 20));

		JourneyLiveResponseDto live = orchestratorAt(scenario.returnArrival().plusHours(1).toInstant())
				.live(JOURNEY_ID);

		assertThat(weatherClient.callCount()).isZero();
		assertThat(live.weather()).isNull();
	}
}
