package com.npjourney.journey.replan;

import static com.npjourney.journey.replan.ReplanFixtures.CURRENT_POINT;
import static com.npjourney.journey.replan.ReplanFixtures.EXPERIENCE_ID;
import static com.npjourney.journey.replan.ReplanFixtures.MSG_NO_CANDIDATE;
import static com.npjourney.journey.replan.ReplanFixtures.MSG_NO_FIT;
import static com.npjourney.journey.replan.ReplanFixtures.MSG_NO_TIMING;
import static com.npjourney.journey.replan.ReplanFixtures.SIGHT_ID;
import static com.npjourney.journey.replan.ReplanFixtures.TEXT_ADD_REST;
import static com.npjourney.journey.replan.ReplanFixtures.TEXT_DELAY;
import static com.npjourney.journey.replan.ReplanFixtures.TEXT_PREFER_TRANSIT;
import static com.npjourney.journey.replan.ReplanFixtures.TEXT_REDUCE_WALK;
import static com.npjourney.journey.replan.ReplanFixtures.TRAIL_E_ID;
import static com.npjourney.journey.replan.ReplanFixtures.TRAIL_N_ID;
import static com.npjourney.journey.replan.ReplanFixtures.at;
import static com.npjourney.journey.replan.ReplanFixtures.context;
import static com.npjourney.journey.replan.ReplanFixtures.richPool;
import static com.npjourney.journey.replan.ReplanFixtures.session;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.EditType;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.EditCommit;
import com.npjourney.journey.dto.EditCommitItem;
import com.npjourney.journey.dto.JourneyEditBase;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.integration.EditFixtures;
import com.npjourney.journey.integration.EditFixtures.EditScenario;
import com.npjourney.journey.replan.ReplanPortStubs.StubCandidateSearch;
import com.npjourney.journey.replan.ReplanPortStubs.StubTravelTimeService;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.engine.JourneyEngine;
import com.npjourney.pipeline.orchestration.OrchestrationFixtures;
import com.npjourney.session.entity.SessionCondition;
import java.time.Duration;
import java.time.LocalTime;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

/**
 * ReplanPlanner.plan: 제안과 확정이 공유하는 유일한 계산 함수(AC-RP-F·U·K·T3·P6). 포트는 스텁이고 엔진은 두 가지로 쓴다:
 * 입력 조립·연결 값은 목(mock) 엔진이 받은 PlanInputDto 로, 사유가 결과를 바꾸는지는 실제 JourneyEngine 으로 본다.
 * 시나리오: EditFixtures 일정(장소 1~5, 마지막 동결 2번의 출발 10:55), 구간 이동 기본 10분.
 */
@DisplayName("ReplanPlanner (AC-RP-F·U·K·T3·P6, Spring 없음: 포트 스텁 + 목/실제 엔진)")
class ReplanPlannerTest {

	private static final GeoPointDto FROZEN_LAST_POINT = EditFixtures.spot(2).point();
	private static final String CURRENT_11_10 = "11:10";

	private final StubCandidateSearch search = new StubCandidateSearch();
	private final StubTravelTimeService travel = new StubTravelTimeService();
	private final ReplanPlanner planner = new ReplanPlanner(search, travel, ReplanFixtures.realEngine());

	// ---- 도우미 ----

	private static List<ReplanReason> codes(ReplanReason... values) {
		return Arrays.asList(values);
	}

	private static EditScenario fullReplanScenario() {
		return EditFixtures.scenario().build();
	}

	private static EditScenario frozenScenario() {
		return EditFixtures.scenario().completed(1, 2).build();
	}

	private static void assertBusiness(Runnable action, ErrorCode code, String message) {
		assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class, error -> {
			assertThat(error.errorCode()).isEqualTo(code);
			assertThat(error.getMessage()).isEqualTo(message);
		});
	}

	private static long gapMinutes(JourneyItemResponseDto previous, JourneyItemResponseDto next) {
		return Duration.between(previous.departureTime(), next.arrivalTime()).toMinutes()
				- previous.travelTimeToNextMin();
	}

	private static JourneyItemResponseDto withTravel(JourneyItemResponseDto item, Integer minutes, boolean estimated) {
		return new JourneyItemResponseDto(item.itemId(), item.seqNo(), item.placeType(), item.placeRefId(),
				item.placeName(), item.category(), item.lat(), item.lng(), item.arrivalTime(), item.departureTime(),
				item.durationMin(), minutes, estimated, item.completed(), item.recommendReason(), item.source(),
				item.sourceUrl(), item.addedVia());
	}

	private static List<Long> refIdsOf(List<JourneyItemResponseDto> items) {
		return items.stream().map(JourneyItemResponseDto::placeRefId).toList();
	}

	private static List<JourneyItemResponseDto> newItemsOf(ReplanPlan plan, int frozenCount) {
		return plan.afterItems().subList(frozenCount, plan.afterItems().size());
	}

	private static List<PlaceCategory> categoriesOf(List<JourneyItemResponseDto> items) {
		return items.stream().map(JourneyItemResponseDto::category).toList();
	}

	private ReplanPlan planFull(List<ReplanReason> reasonCodes, List<PlaceCandidateDto> pool) {
		return planFull(session(), reasonCodes, pool);
	}

	private ReplanPlan planFull(SessionCondition session, List<ReplanReason> reasonCodes,
			List<PlaceCandidateDto> pool) {
		search.respondWith(pool);
		return planner.plan(context(fullReplanScenario(), session, reasonCodes, at("09:00")));
	}

	private ReplanPlan planFrozen(SessionCondition session,
			List<ReplanReason> reasonCodes, List<PlaceCandidateDto> pool) {
		search.respondWith(pool);
		return planner.plan(context(frozenScenario(), session, reasonCodes, at(CURRENT_11_10)));
	}

	// =====================================================================
	// 입력 조립 · 연결 값 (목 엔진: 엔진이 받은 PlanInputDto 와 스크립트한 결과로 조립 결과를 본다)
	// =====================================================================

	@Nested
	@DisplayName("입력 조립과 결과 조립 (목 엔진)")
	class WithScriptedEngine {

		private final JourneyEngine engine = mock(JourneyEngine.class);
		private final ReplanPlanner scripted = new ReplanPlanner(search, travel, engine);

		private PlaceCandidateDto sight = ReplanFixtures.sight();
		private PlaceCandidateDto experience = ReplanFixtures.experience();

		private void givenEngineReturns(TimelineDto timeline) {
			given(engine.plan(any(PlanInputDto.class), any(TravelTimeMatrix.class))).willReturn(timeline);
		}

		/** 동결(1·2번 완료) 일정 + 새 구간 [SIGHT 11:20~12:00, EXPERIENCE 12:10~13:00]. */
		private TimelineDto frozenSegmentTimeline() {
			return ReplanFixtures.timelineOf(CURRENT_11_10,
					ReplanFixtures.slotOf(1, sight, "11:20", "12:00", 10, false),
					ReplanFixtures.slotOf(2, experience, "12:10", "13:00", null, false));
		}

		private PlanInputDto capturedInput() {
			ArgumentCaptor<PlanInputDto> captor = ArgumentCaptor.forClass(PlanInputDto.class);
			verify(engine).plan(captor.capture(), any(TravelTimeMatrix.class));
			return captor.getValue();
		}

		// ---- 입력 조립 (2.6 1단계) ----

		@Test
		@DisplayName("AC-RP-F1·B14 엔진 입력: origin=현재 위치, startTime=currentTime(Seoul +09:00), 완료 장소는 candidates 에서 빠지고 lockedItems 에 들어간다")
		void engineInputIsAssembledFromContext() {
			EditScenario scenario = frozenScenario();
			search.respondWith(ReplanFixtures.poolWithFrozenPlaces());
			givenEngineReturns(frozenSegmentTimeline());
			OffsetDateTime currentUtc = OffsetDateTime.parse("2026-10-17T02:10:00Z");

			scripted.plan(context(scenario, session(WalkLevel.HARD, RestLevel.BASIC, LocalTime.of(17, 0)),
					StaminaLevel.ACTIVE, codes(ReplanReason.DELAY), null, currentUtc, CURRENT_POINT));

			PlanInputDto input = capturedInput();
			assertThat(input.origin()).isEqualTo(CURRENT_POINT);
			assertThat(input.startTime()).isEqualTo(at(CURRENT_11_10));
			assertThat(input.startTime().getOffset()).isEqualTo(ZoneOffset.ofHours(9));
			assertThat(input.endTime()).isEqualTo(at("17:00"));
			assertThat(input.returnPoint()).isEqualTo(EditFixtures.ORIGIN);
			assertThat(input.restMin()).isEqualTo(15);
			assertThat(input.transport()).isEqualTo(TransportType.PRIVATE_CAR);
			assertThat(input.walkLevel()).isEqualTo(WalkLevel.HARD);
			assertThat(input.staminaLevel()).isEqualTo(StaminaLevel.ACTIVE);
			assertThat(input.companion()).isEqualTo("부모님");
			assertThat(input.candidates()).extracting(PlaceCandidateDto::placeRefId)
					.as("완료 장소(910001·910002)는 후보에서 빠지고 입력 순서가 보존된다")
					.containsExactly(SIGHT_ID, EXPERIENCE_ID, ReplanFixtures.SIGHT_ALT_ID);
			assertThat(input.lockedItems()).extracting(TimelineSlotDto::seqNo).containsExactly(1, 2);
			assertThat(input.lockedItems()).extracting(TimelineSlotDto::placeRefId)
					.containsExactly(EditFixtures.spot(1).placeRefId(), EditFixtures.spot(2).placeRefId());
			assertThat(input.lockedItems()).extracting(TimelineSlotDto::stayMin).containsExactly(90, 60);
			assertThat(input.lockedItems().get(1).departure().toInstant())
					.isEqualTo(scenario.row(2).departure().toInstant());
			assertThat(input.lockedItems().get(1).arrival().toInstant())
					.isEqualTo(scenario.row(2).arrival().toInstant());
		}

		@Test
		@DisplayName("AC-RP-F1 세션에 값이 없으면 endTime 은 출발일 18:00, restMin 은 null, walkLevel 은 NORMAL, 교통수단이 없으면 PRIVATE_CAR 다")
		void defaultsAreAppliedWhenSessionHasNoValues() {
			EditScenario scenario = fullReplanScenario();
			SessionCondition bare = OrchestrationFixtures.session().walkLevel(null).restLevel(null).times(LocalTime.of(8, 0), null)
					.build();
			search.respondWith(List.of(sight));
			givenEngineReturns(ReplanFixtures.timelineOf("09:00",
					ReplanFixtures.slotOf(1, sight, "09:10", "09:50", null, false)));

			scripted.plan(new ReplanContext(ReplanFixtures.withTransport(scenario.base(), null), bare, null,
					codes(ReplanReason.DELAY), null, at("09:00"), CURRENT_POINT));

			PlanInputDto input = capturedInput();
			assertThat(input.endTime()).isEqualTo(at("18:00"));
			assertThat(input.restMin()).isNull();
			assertThat(input.walkLevel()).isEqualTo(WalkLevel.NORMAL);
			assertThat(input.transport()).isEqualTo(TransportType.PRIVATE_CAR);
			assertThat(input.staminaLevel()).isNull();
			assertThat(input.lockedItems()).isEmpty();
		}

		@Test
		@DisplayName("AC-RP-F1 Journey 의 교통수단(PUBLIC_TRANSPORT)과 OFTEN 휴식(30)이 그대로 엔진 입력이 된다")
		void journeyTransportAndOftenRestArePassedThrough() {
			EditScenario scenario = fullReplanScenario();
			search.respondWith(List.of(sight));
			givenEngineReturns(ReplanFixtures.timelineOf("09:00",
					ReplanFixtures.slotOf(1, sight, "09:10", "09:50", null, false)));

			scripted.plan(new ReplanContext(ReplanFixtures.withTransport(scenario.base(),
					TransportType.PUBLIC_TRANSPORT), session(WalkLevel.NORMAL, RestLevel.OFTEN, LocalTime.of(18, 0)),
					null, codes(ReplanReason.DELAY), null, at("09:00"), CURRENT_POINT));

			PlanInputDto input = capturedInput();
			assertThat(input.transport()).isEqualTo(TransportType.PUBLIC_TRANSPORT);
			assertThat(input.restMin()).isEqualTo(30);
		}

		@Test
		@DisplayName("AC-RP-F12 1·3번만 완료(2번 건너뜀)면 1~3번이 모두 동결이고 2번 장소도 후보에서 제외된다")
		void skippedItemInsideFrozenPrefixIsLockedAndExcluded() {
			EditScenario scenario = EditFixtures.scenario().completed(1, 3).build();
			List<PlaceCandidateDto> pool = new ArrayList<>();
			pool.add(EditFixtures.spot(2).candidate(0.99));
			pool.add(EditFixtures.spot(1).candidate(0.98));
			pool.add(EditFixtures.spot(3).candidate(0.97));
			pool.add(experience);
			search.respondWith(pool);
			givenEngineReturns(ReplanFixtures.timelineOf("12:00",
					ReplanFixtures.slotOf(1, experience, "12:10", "13:00", null, false)));

			ReplanPlan plan = scripted.plan(context(scenario, session(), codes(ReplanReason.DELAY), at("12:00")));

			PlanInputDto input = capturedInput();
			assertThat(input.lockedItems()).extracting(TimelineSlotDto::seqNo).containsExactly(1, 2, 3);
			assertThat(input.candidates()).extracting(PlaceCandidateDto::placeRefId)
					.containsExactly(EXPERIENCE_ID);
			assertThat(plan.commit().firstChangedIndex()).isEqualTo(3);
			assertThat(plan.afterItems()).hasSize(4);
			assertThat(plan.commit().items()).extracting(EditCommitItem::keptItemId)
					.containsExactly(101L, 102L, 103L, null);
		}

		// ---- 이동시간 행렬 1회 + 보조 지점 (2.6 2단계, AC-RP-F10) ----

		@Test
		@DisplayName("AC-RP-F10 buildMatrix 는 요청당 정확히 1회, origin=현재 위치, 후보 끝에 [마지막 동결 항목, 귀가지] 보조 지점이 붙고 엔진 후보에는 없다")
		void matrixIsBuiltOnceWithAuxiliaryPoints() {
			search.respondWith(ReplanFixtures.poolWithFrozenPlaces());
			givenEngineReturns(frozenSegmentTimeline());

			scripted.plan(context(frozenScenario(), session(), codes(ReplanReason.DELAY), at(CURRENT_11_10)));

			assertThat(travel.callCount()).isEqualTo(1);
			StubTravelTimeService.Call call = travel.calls().get(0);
			assertThat(call.origin()).isEqualTo(CURRENT_POINT);
			assertThat(call.transport()).isEqualTo(TransportType.PRIVATE_CAR);
			assertThat(call.transactionActive()).isFalse();
			List<PlaceCandidateDto> candidates = call.candidates();
			assertThat(candidates).hasSize(3 + 2);
			assertThat(candidates.subList(0, 3)).isEqualTo(capturedInput().candidates());
			List<PlaceCandidateDto> auxiliary = candidates.subList(3, candidates.size());
			assertThat(auxiliary).extracting(PlaceCandidateDto::point)
					.containsExactlyInAnyOrder(FROZEN_LAST_POINT, EditFixtures.ORIGIN);
			assertThat(auxiliary).anySatisfy(candidate -> {
				assertThat(candidate.point()).isEqualTo(FROZEN_LAST_POINT);
				assertThat(candidate.placeRefId()).isEqualTo(EditFixtures.spot(2).placeRefId());
			});
			assertThat(auxiliary).anySatisfy(candidate -> {
				assertThat(candidate.point()).isEqualTo(EditFixtures.ORIGIN);
				assertThat(candidate.placeType()).isEqualTo(PlaceType.LOCAL_POI);
				assertThat(candidate.placeRefId()).isEqualTo(0L);
			});
		}

		@Test
		@DisplayName("AC-RP-F10 현재 위치 == 출발지(귀가지)이면 귀가지 보조 지점이 없고, 동결도 없으면 보조 지점이 없다")
		void auxiliaryPointsDependOnFrozenAndReturnPoint() {
			search.respondWith(ReplanFixtures.poolWithFrozenPlaces());
			givenEngineReturns(frozenSegmentTimeline());

			scripted.plan(context(frozenScenario(), session(), null, codes(ReplanReason.DELAY), null,
					at(CURRENT_11_10), EditFixtures.ORIGIN));
			StubTravelTimeService.Call frozenAtOrigin = travel.calls().get(0);

			assertThat(frozenAtOrigin.candidates()).hasSize(3 + 1);
			assertThat(frozenAtOrigin.candidates().get(3).point()).isEqualTo(FROZEN_LAST_POINT);
			assertThat(frozenAtOrigin.origin()).isEqualTo(EditFixtures.ORIGIN);
		}

		@Test
		@DisplayName("AC-RP-F10 전체 재계획에서 현재 위치 ≠ 출발지면 귀가지만, 현재 위치 == 출발지면 보조 지점 없이 후보만 넘긴다")
		void fullReplanAuxiliaryPoints() {
			search.respondWith(List.of(sight, experience));
			givenEngineReturns(ReplanFixtures.timelineOf("09:00",
					ReplanFixtures.slotOf(1, sight, "09:10", "09:50", null, false)));

			scripted.plan(context(fullReplanScenario(), session(), codes(ReplanReason.DELAY), at("09:00")));
			scripted.plan(context(fullReplanScenario(), session(), null, codes(ReplanReason.DELAY), null,
					at("09:00"), EditFixtures.ORIGIN));

			List<PlaceCandidateDto> awayFromOrigin = travel.calls().get(0).candidates();
			List<PlaceCandidateDto> atOrigin = travel.calls().get(1).candidates();
			assertThat(awayFromOrigin).hasSize(3);
			assertThat(awayFromOrigin.get(2).point()).isEqualTo(EditFixtures.ORIGIN);
			assertThat(atOrigin).containsExactly(sight, experience);
		}

		// ---- 결과 조립 (2.6 4단계, AC-RP-F2·F3·F4·F5·F6) ----

		@Test
		@DisplayName("AC-RP-F2 동결 항목은 모든 값이 그대로이고 연결 항목은 travelTimeToNextMin·travelEstimated 만 \"연결 항목 → 새 첫 항목\" 값으로 바뀐다")
		void frozenItemsStayAndOnlyBoundaryTravelChanges() {
			EditScenario scenario = frozenScenario();
			search.respondWith(ReplanFixtures.poolWithFrozenPlaces());
			givenEngineReturns(frozenSegmentTimeline());
			travel.withLeg(FROZEN_LAST_POINT, sight.point(), 7, true);

			ReplanPlan plan = scripted.plan(context(scenario, session(), codes(ReplanReason.DELAY),
					at(CURRENT_11_10)));

			List<JourneyItemResponseDto> before = scenario.response().items();
			assertThat(plan.beforeItems()).isEqualTo(before);
			assertThat(plan.afterItems()).hasSize(4);
			assertThat(plan.afterItems().get(0)).isEqualTo(before.get(0));
			assertThat(plan.afterItems().get(1)).isEqualTo(withTravel(before.get(1), 7, true));
			assertThat(before.get(1).travelTimeToNextMin()).as("저장된 값은 다른 값이다").isNotEqualTo(7);
			assertThat(plan.afterItems().get(1).arrivalTime()).isEqualTo(before.get(1).arrivalTime());
			assertThat(plan.afterItems().get(1).departureTime()).isEqualTo(before.get(1).departureTime());
			assertThat(plan.afterItems().get(1).completed()).isTrue();
		}

		@Test
		@DisplayName("AC-RP-F3 이동값이 시각 간격(25분)보다 크면 간격으로 클램프되어 대기 간격이 0 이 된다(음수 없음)")
		void boundaryTravelIsClampedToTheGap() {
			EditScenario scenario = frozenScenario();
			search.respondWith(ReplanFixtures.poolWithFrozenPlaces());
			givenEngineReturns(frozenSegmentTimeline());
			travel.withLeg(FROZEN_LAST_POINT, sight.point(), 40, true);

			ReplanPlan plan = scripted.plan(context(scenario, session(), codes(ReplanReason.DELAY),
					at(CURRENT_11_10)));

			JourneyItemResponseDto boundary = plan.afterItems().get(1);
			JourneyItemResponseDto firstNew = plan.afterItems().get(2);
			long gap = Duration.between(boundary.departureTime(), firstNew.arrivalTime()).toMinutes();
			assertThat(gap).isEqualTo(25);
			assertThat(boundary.travelTimeToNextMin()).isEqualTo(25);
			assertThat(boundary.travelEstimated()).isTrue();
			assertThat(gapMinutes(boundary, firstNew)).isZero();
		}

		@Test
		@DisplayName("AC-RP-F3 이동값이 간격 이하이면 이동값 그대로이고 그 차이가 현재 시각까지의 대기·지연(0 이상)이다")
		void boundaryTravelKeepsLegWhenWithinGap() {
			search.respondWith(ReplanFixtures.poolWithFrozenPlaces());
			givenEngineReturns(frozenSegmentTimeline());
			travel.withLeg(FROZEN_LAST_POINT, sight.point(), 7, false);

			ReplanPlan plan = scripted.plan(context(frozenScenario(), session(), codes(ReplanReason.DELAY),
					at(CURRENT_11_10)));

			JourneyItemResponseDto boundary = plan.afterItems().get(1);
			assertThat(boundary.travelTimeToNextMin()).isEqualTo(7);
			assertThat(boundary.travelEstimated()).isFalse();
			assertThat(gapMinutes(boundary, plan.afterItems().get(2))).isEqualTo(18);
		}

		@Test
		@DisplayName("AC-RP-F2 새 항목: itemId=null, seqNo 는 동결 개수 뒤로 이어지고 미완료·이유 없음·addedVia=REPLAN, 장소·시각은 엔진 슬롯 값이다")
		void newItemsComeFromEngineSlots() {
			search.respondWith(ReplanFixtures.poolWithFrozenPlaces());
			givenEngineReturns(frozenSegmentTimeline());

			ReplanPlan plan = scripted.plan(context(frozenScenario(), session(), codes(ReplanReason.DELAY),
					at(CURRENT_11_10)));

			List<JourneyItemResponseDto> added = newItemsOf(plan, 2);
			assertThat(added).extracting(JourneyItemResponseDto::seqNo).containsExactly(3, 4);
			assertThat(added).extracting(JourneyItemResponseDto::itemId).containsOnlyNulls();
			assertThat(added).extracting(JourneyItemResponseDto::completed).containsOnly(false);
			assertThat(added).extracting(JourneyItemResponseDto::recommendReason).containsOnlyNulls();
			assertThat(added).extracting(JourneyItemResponseDto::addedVia).containsOnly(AddedVia.REPLAN);
			JourneyItemResponseDto first = added.get(0);
			assertThat(first.placeType()).isEqualTo(PlaceType.LOCAL_POI);
			assertThat(first.placeRefId()).isEqualTo(SIGHT_ID);
			assertThat(first.placeName()).isEqualTo(sight.name());
			assertThat(first.category()).isEqualTo(PlaceCategory.SIGHTSEEING);
			assertThat(first.lat()).isEqualTo(sight.point().lat());
			assertThat(first.lng()).isEqualTo(sight.point().lng());
			assertThat(first.arrivalTime()).isEqualTo(at("11:20"));
			assertThat(first.departureTime()).isEqualTo(at("12:00"));
			assertThat(first.durationMin()).isEqualTo(40);
			assertThat(first.travelTimeToNextMin()).isEqualTo(10);
			assertThat(first.travelEstimated()).isFalse();
			assertThat(first.source()).isEqualTo(DataSource.PLAN_B_TEAM);
			assertThat(added.get(1).travelTimeToNextMin()).isNull();
			assertThat(added.get(0).arrivalTime().getOffset()).isEqualTo(ZoneOffset.ofHours(9));
		}

		@Test
		@DisplayName("AC-RP-F6 동결 구간이 있으면 헤더 출발 시각·출발 이동은 저장값 그대로, 귀가 이동·귀가 도착은 엔진 값이다")
		void frozenReplanKeepsDepartureAndOriginTravel() {
			EditScenario scenario = frozenScenario();
			search.respondWith(ReplanFixtures.poolWithFrozenPlaces());
			givenEngineReturns(frozenSegmentTimeline());

			ReplanPlan plan = scripted.plan(context(scenario, session(), codes(ReplanReason.DELAY),
					at(CURRENT_11_10)));

			assertThat(plan.beforeTiming()).isEqualTo(scenario.response().timing());
			assertThat(plan.afterTiming().departureTime()).isEqualTo(scenario.response().timing().departureTime());
			assertThat(plan.afterTiming().originTravelMin()).isEqualTo(scenario.originTravelMin());
			assertThat(plan.afterTiming().originTravelEstimated()).isEqualTo(scenario.originTravelEstimated());
			assertThat(plan.afterTiming().returnTravelMin()).isEqualTo(12);
			assertThat(plan.afterTiming().returnTravelEstimated()).isTrue();
			assertThat(plan.afterTiming().returnArrivalTime()).isEqualTo(at("13:12"));
		}

		@Test
		@DisplayName("AC-RP-F6 commit: REPLAN, firstChangedIndex=동결 개수, 동결 항목은 keptItemId·새 항목은 null, 이력용 사유·텍스트, departureTime=null")
		void commitForFrozenReplan() {
			EditScenario scenario = frozenScenario();
			search.respondWith(ReplanFixtures.poolWithFrozenPlaces());
			givenEngineReturns(frozenSegmentTimeline());
			travel.withLeg(FROZEN_LAST_POINT, sight.point(), 7, true);

			ReplanPlan plan = scripted.plan(context(scenario, session(), null,
					codes(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST), "다리가 아파요", at(CURRENT_11_10),
					CURRENT_POINT));

			EditCommit commit = plan.commit();
			assertThat(commit.editType()).isEqualTo(EditType.REPLAN);
			assertThat(commit.baseFingerprint()).isEqualTo(scenario.base().fingerprint());
			assertThat(commit.firstChangedIndex()).isEqualTo(2);
			assertThat(commit.removedByRemoveOp()).isEmpty();
			assertThat(commit.reasonCodes()).containsExactly(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST);
			assertThat(commit.reasonText()).isEqualTo("다리가 아파요");
			assertThat(commit.departureTime()).isNull();
			assertThat(commit.originTravelMin()).isEqualTo(scenario.originTravelMin());
			assertThat(commit.originTravelEstimated()).isEqualTo(scenario.originTravelEstimated());
			assertThat(commit.returnTravelMin()).isEqualTo(12);
			assertThat(commit.returnTravelEstimated()).isTrue();
			assertThat(commit.items()).extracting(EditCommitItem::keptItemId).containsExactly(101L, 102L, null, null);
			assertThat(commit.items()).extracting(EditCommitItem::addedVia)
					.containsExactly(AddedVia.INITIAL, AddedVia.INITIAL, AddedVia.REPLAN, AddedVia.REPLAN);
			assertThat(commit.items().get(1).travelTimeToNextMin()).isEqualTo(7);
			assertThat(commit.items().get(1).travelEstimated()).isTrue();
			for (int index = 0; index < commit.items().size(); index++) {
				EditCommitItem item = commit.items().get(index);
				JourneyItemResponseDto shown = plan.afterItems().get(index);
				assertThat(item.placeRefId()).isEqualTo(shown.placeRefId());
				assertThat(item.arrivalTime()).isEqualTo(shown.arrivalTime());
				assertThat(item.departureTime()).isEqualTo(shown.departureTime());
				assertThat(item.durationMin()).isEqualTo(shown.durationMin());
				assertThat(item.travelTimeToNextMin()).isEqualTo(shown.travelTimeToNextMin());
			}
			assertThat(plan.codes()).containsExactly(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST);
			assertThat(plan.reasonText()).isEqualTo(TEXT_REDUCE_WALK + " " + TEXT_ADD_REST);
		}

		@Test
		@DisplayName("AC-RP-F4·F5 완료 항목이 없으면 전체 재계획: 모두 새 행, firstChangedIndex=0, 헤더 출발 시각=currentTime(+09:00), 출발 이동=엔진 값")
		void fullReplanReplacesEverythingAndUpdatesDeparture() {
			EditScenario scenario = fullReplanScenario();
			search.respondWith(List.of(sight, experience));
			givenEngineReturns(ReplanFixtures.timelineOf("09:30",
					ReplanFixtures.slotOf(1, sight, "09:40", "10:20", 10, true),
					ReplanFixtures.slotOf(2, experience, "10:30", "11:20", null, false)));
			OffsetDateTime currentUtc = OffsetDateTime.parse("2026-10-17T00:30:00Z");

			ReplanPlan plan = scripted.plan(context(scenario, session(), null, codes(ReplanReason.DELAY), null,
					currentUtc, CURRENT_POINT));

			assertThat(plan.afterItems()).extracting(JourneyItemResponseDto::itemId).containsOnlyNulls();
			assertThat(plan.afterItems()).extracting(JourneyItemResponseDto::seqNo).containsExactly(1, 2);
			assertThat(plan.afterItems()).extracting(JourneyItemResponseDto::addedVia).containsOnly(AddedVia.REPLAN);
			assertThat(plan.beforeItems()).hasSize(5);
			assertThat(plan.commit().firstChangedIndex()).isZero();
			assertThat(plan.commit().items()).extracting(EditCommitItem::keptItemId).containsOnlyNulls();
			assertThat(plan.commit().departureTime()).isEqualTo(at("09:30"));
			assertThat(plan.commit().departureTime().getOffset()).isEqualTo(ZoneOffset.ofHours(9));
			assertThat(plan.afterTiming().departureTime()).isEqualTo(at("09:30"));
			assertThat(plan.afterTiming().originTravelMin()).isEqualTo(10);
			assertThat(plan.afterTiming().originTravelEstimated()).isFalse();
			assertThat(plan.commit().originTravelMin()).isEqualTo(10);
			assertThat(plan.afterTiming().returnTravelMin()).isEqualTo(12);
			assertThat(plan.afterTiming().returnArrivalTime()).isEqualTo(at("11:32"));
			assertThat(plan.beforeTiming()).isEqualTo(scenario.response().timing());
		}

		@Test
		@DisplayName("AC-RP-F11 모든 항목이 완료돼도 새 카테고리 후보가 있으면 새 구간이 뒤에 이어진다(firstChangedIndex=5)")
		void allCompletedAppendsNewSegment() {
			EditScenario scenario = EditFixtures.scenario().completed(1, 2, 3, 4, 5).build();
			PlaceCandidateDto commercial = ReplanFixtures.candidate(920_007L, PlaceType.LOCAL_POI,
					PlaceCategory.COMMERCIAL, null, 0.5, 30, null, 7);
			search.respondWith(List.of(EditFixtures.spot(1).candidate(), commercial));
			givenEngineReturns(ReplanFixtures.timelineOf("13:40",
					ReplanFixtures.slotOf(1, commercial, "13:50", "14:20", null, false)));

			ReplanPlan plan = scripted.plan(context(scenario, session(), codes(ReplanReason.DELAY), at("13:40")));

			assertThat(plan.afterItems()).hasSize(6);
			assertThat(plan.commit().firstChangedIndex()).isEqualTo(5);
			assertThat(plan.afterItems().get(5).itemId()).isNull();
			assertThat(plan.afterItems().get(5).seqNo()).isEqualTo(6);
			assertThat(plan.afterItems().get(4).travelTimeToNextMin()).as("연결 항목(5번)의 이동은 새 첫 항목 값으로 갱신된다")
					.isEqualTo(10);
		}

		// ---- 오류 (2.6 / 2.2) ----

		@Test
		@DisplayName("AC-RP-K6 출발·귀가 정보(timing)가 없으면 400 'MSG_NO_TIMING' 이고 후보 검색·이동시간·엔진을 부르지 않는다")
		void missingTimingIsRejectedBeforeAnyPort() {
			JourneyEditBase base = ReplanFixtures.withoutTiming(frozenScenario().base());
			ReplanContext context = new ReplanContext(base, session(), null, codes(ReplanReason.DELAY), null,
					at(CURRENT_11_10), CURRENT_POINT);

			assertBusiness(() -> scripted.plan(context), ErrorCode.INVALID_REQUEST, MSG_NO_TIMING);

			assertThat(search.callCount()).isZero();
			assertThat(travel.callCount()).isZero();
			verify(engine, never()).plan(any(), any());
		}

		@Test
		@DisplayName("AC-RP-K1 후보 검색이 빈 목록이면 400 NO_CANDIDATE 메시지이고 이동시간·엔진을 부르지 않는다")
		void emptySearchResultIsRejected() {
			search.respondWith(List.of());

			assertBusiness(() -> scripted.plan(context(frozenScenario(), session(), codes(ReplanReason.DELAY),
					at(CURRENT_11_10))), ErrorCode.INVALID_REQUEST, MSG_NO_CANDIDATE);

			assertThat(search.callCount()).isEqualTo(1);
			assertThat(travel.callCount()).isZero();
			verify(engine, never()).plan(any(), any());
		}

		@Test
		@DisplayName("AC-RP-K2 후보가 모두 동결 장소이면(완료 제외 후 0건) 400 NO_CANDIDATE 이고 이동시간을 부르지 않는다")
		void onlyFrozenPlacesLeftIsRejected() {
			search.respondWith(List.of(EditFixtures.spot(1).candidate(), EditFixtures.spot(2).candidate()));

			assertBusiness(() -> scripted.plan(context(frozenScenario(), session(), codes(ReplanReason.DELAY),
					at(CURRENT_11_10))), ErrorCode.INVALID_REQUEST, MSG_NO_CANDIDATE);

			assertThat(travel.callCount()).isZero();
			verify(engine, never()).plan(any(), any());
		}

		@Test
		@DisplayName("AC-RP-K2 REDUCE_WALK 로 후보가 전부 걸러져도 400 NO_CANDIDATE 이고 이동시간을 부르지 않는다")
		void reduceWalkEmptyingThePoolIsRejected() {
			search.respondWith(List.of(ReplanFixtures.trailNormal()));

			assertBusiness(() -> scripted.plan(context(fullReplanScenario(),
					session(WalkLevel.NORMAL, null, LocalTime.of(18, 0)), codes(ReplanReason.REDUCE_WALK),
					at("09:00"))), ErrorCode.INVALID_REQUEST, MSG_NO_CANDIDATE);

			assertThat(travel.callCount()).isZero();
			verify(engine, never()).plan(any(), any());
		}

		@Test
		@DisplayName("AC-RP-K3 엔진이 빈 타임라인을 돌려주면(마감 초과) 동결 구간이 있어도 400 MSG_NO_FIT 이다")
		void emptyTimelineIsRejectedEvenWithFrozenItems() {
			search.respondWith(ReplanFixtures.poolWithFrozenPlaces());
			givenEngineReturns(new TimelineDto(at(CURRENT_11_10), null, false, List.of(), null, false,
					at(CURRENT_11_10)));

			assertBusiness(() -> scripted.plan(context(frozenScenario(), session(), codes(ReplanReason.DELAY),
					at(CURRENT_11_10))), ErrorCode.INVALID_REQUEST, MSG_NO_FIT);
		}

		@Test
		@DisplayName("AC-RP-K7 이동시간 포트가 ROUTE_CALL_FAILED 를 던지면 그대로 전파되고 엔진을 부르지 않는다")
		void routeFailureIsPropagated() {
			BusinessException failure = new BusinessException(ErrorCode.ROUTE_CALL_FAILED);
			search.respondWith(ReplanFixtures.poolWithFrozenPlaces());
			travel.failWith(failure);

			assertThatThrownBy(() -> scripted.plan(context(frozenScenario(), session(), codes(ReplanReason.DELAY),
					at(CURRENT_11_10)))).isSameAs(failure);

			verify(engine, never()).plan(any(), any());
		}

		@Test
		@DisplayName("후보 검색 포트는 요청당 1회, 세션 조건을 받고, 호출은 트랜잭션 밖이다")
		void candidateSearchIsCalledOnceWithTheSession() {
			SessionCondition session = session();
			search.respondWith(ReplanFixtures.poolWithFrozenPlaces());
			givenEngineReturns(frozenSegmentTimeline());

			scripted.plan(context(frozenScenario(), session, codes(ReplanReason.DELAY), at(CURRENT_11_10)));

			assertThat(search.calls()).hasSize(1);
			assertThat(search.calls().get(0).session()).isSameAs(session);
			assertThat(search.calls().get(0).transactionActive()).isFalse();
		}
	}

	// =====================================================================
	// 사유가 결과를 실제로 바꾼다 (실제 엔진, 기준선 = DELAY 단독)
	// =====================================================================

	@Test
	@DisplayName("AC-RP-U1 REDUCE_WALK 가 결과를 바꾼다(교체): 세션 NORMAL 에서 기준선 TRAIL=T_N(NORMAL), REDUCE_WALK TRAIL=T_E(EASY)")
	void reduceWalkReplacesTheTrail() {
		ReplanPlan baseline = planFull(codes(ReplanReason.DELAY), richPool());
		ReplanPlan reduced = planFull(codes(ReplanReason.REDUCE_WALK), richPool());

		assertThat(refIdsOf(baseline.afterItems())).contains(TRAIL_N_ID).doesNotContain(TRAIL_E_ID);
		assertThat(refIdsOf(reduced.afterItems())).contains(TRAIL_E_ID).doesNotContain(TRAIL_N_ID);
		assertThat(reduced.afterItems()).isNotEqualTo(baseline.afterItems());
		assertThat(categoriesOf(reduced.afterItems())).as("TRAIL 이 다른 코스로 바뀔 뿐 카테고리 구성은 같다")
				.isEqualTo(categoriesOf(baseline.afterItems()));
	}

	@Test
	@DisplayName("AC-RP-U1 REDUCE_WALK 가 결과를 바꾼다(제거): TRAIL 후보가 NORMAL 코스뿐이면 TRAIL 슬롯이 사라져 슬롯 수가 줄어든다")
	void reduceWalkRemovesTheTrailWhenOnlyNormalCourseExists() {
		List<PlaceCandidateDto> pool = List.of(ReplanFixtures.trailNormal(), ReplanFixtures.food(),
				ReplanFixtures.sight());

		ReplanPlan baseline = planFull(codes(ReplanReason.DELAY), pool);
		ReplanPlan reduced = planFull(codes(ReplanReason.REDUCE_WALK), pool);

		assertThat(baseline.afterItems()).hasSize(3);
		assertThat(categoriesOf(baseline.afterItems())).contains(PlaceCategory.TRAIL);
		assertThat(reduced.afterItems()).hasSize(2);
		assertThat(categoriesOf(reduced.afterItems())).doesNotContain(PlaceCategory.TRAIL);
	}

	@Test
	@DisplayName("AC-RP-U1c 세션이 EASY 이면 REDUCE_WALK 로 결과가 바뀌지 않는 것이 정상이고 오류가 아니다")
	void reduceWalkDoesNotChangeEasySession() {
		List<PlaceCandidateDto> pool = List.of(ReplanFixtures.trailEasy(), ReplanFixtures.food(),
				ReplanFixtures.sight());
		SessionCondition easy = session(WalkLevel.EASY, null, LocalTime.of(18, 0));

		ReplanPlan baseline = planFull(easy, codes(ReplanReason.DELAY), pool);
		ReplanPlan reduced = planFull(easy, codes(ReplanReason.REDUCE_WALK), pool);

		assertThat(reduced.afterItems()).isEqualTo(baseline.afterItems());
		assertThat(reduced.afterTiming()).isEqualTo(baseline.afterTiming());
	}

	@Test
	@DisplayName("AC-RP-U2 ADD_REST: 세션 휴식 없음(0)에서 새 구간 인접 쌍의 휴식이 0 → 30 이 되고 기준선과 도착 시각이 다르다")
	void addRestInsertsThirtyMinutes() {
		ReplanPlan baseline = planFull(codes(ReplanReason.DELAY), richPool());
		ReplanPlan rested = planFull(codes(ReplanReason.ADD_REST), richPool());

		assertThat(rested.afterItems().size()).isGreaterThanOrEqualTo(2);
		for (int index = 0; index + 1 < baseline.afterItems().size(); index++) {
			assertThat(gapMinutes(baseline.afterItems().get(index), baseline.afterItems().get(index + 1))).isZero();
		}
		for (int index = 0; index + 1 < rested.afterItems().size(); index++) {
			assertThat(gapMinutes(rested.afterItems().get(index), rested.afterItems().get(index + 1)))
					.as("쌍 (%d,%d) 의 휴식", index + 1, index + 2).isEqualTo(30);
		}
		assertThat(rested.afterItems().get(1).arrivalTime())
				.isNotEqualTo(baseline.afterItems().get(1).arrivalTime());
	}

	@Test
	@DisplayName("AC-RP-U2 세션 휴식이 이미 OFTEN(30)이면 ADD_REST 는 max 라 결과가 기준선과 같다")
	void addRestIsNoopForOftenSession() {
		SessionCondition often = session(WalkLevel.NORMAL, RestLevel.OFTEN,
				LocalTime.of(18, 0));

		ReplanPlan baseline = planFull(often, codes(ReplanReason.DELAY), richPool());
		ReplanPlan rested = planFull(often, codes(ReplanReason.ADD_REST), richPool());

		assertThat(rested.afterItems()).isEqualTo(baseline.afterItems());
	}

	@Test
	@DisplayName("AC-RP-U3 PREFER_TRANSIT: TravelTimeService 가 PUBLIC_TRANSPORT 를 받고(기준선은 PRIVATE_CAR) 이동시간이 달라져 시각이 바뀐다")
	void preferTransitChangesTransportAndTimes() {
		travel.publicTransportExtraMin(5);

		ReplanPlan baseline = planFull(codes(ReplanReason.DELAY), richPool());
		ReplanPlan transit = planFull(codes(ReplanReason.PREFER_TRANSIT), richPool());

		assertThat(travel.calls()).extracting(StubTravelTimeService.Call::transport)
				.containsExactly(TransportType.PRIVATE_CAR, TransportType.PUBLIC_TRANSPORT);
		assertThat(transit.afterItems().get(0).arrivalTime()).isEqualTo(at("09:15"));
		assertThat(baseline.afterItems().get(0).arrivalTime()).isEqualTo(at("09:10"));
		assertThat(transit.afterItems()).isNotEqualTo(baseline.afterItems());
	}

	@Test
	@DisplayName("AC-RP-U4 DELAY: 새 첫 항목 도착 = currentTime + 이동(현재 위치→첫 항목), 이동시간 입력 origin 은 요청 위치이고 before 와 시각이 다르다")
	void delayStartsFromCurrentTimeAndPlace() {
		ReplanPlan plan = planFull(codes(ReplanReason.DELAY), richPool());

		JourneyItemResponseDto first = plan.afterItems().get(0);
		GeoPointDto firstPoint = new GeoPointDto(first.lat(), first.lng());
		int originLeg = travel.legOf(CURRENT_POINT, firstPoint, TransportType.PRIVATE_CAR).durationMin();
		assertThat(first.arrivalTime()).isEqualTo(at("09:00").plusMinutes(originLeg));
		assertThat(travel.calls().get(0).origin()).isEqualTo(CURRENT_POINT);
		assertThat(plan.afterTiming().originTravelMin()).isEqualTo(originLeg);
		assertThat(first.arrivalTime()).isNotEqualTo(plan.beforeItems().get(0).arrivalTime());
		assertThat(plan.reasonText()).isEqualTo(TEXT_DELAY);
	}

	@Test
	@DisplayName("AC-RP-U5 WEATHER: 후보에 TRAIL·SIGHTSEEING·FOOD 가 있으면 새 구간에 TRAIL·SIGHTSEEING 슬롯이 없다")
	void weatherRemovesOutdoorSlots() {
		ReplanPlan baseline = planFull(codes(ReplanReason.DELAY), richPool());
		ReplanPlan indoor = planFull(codes(ReplanReason.WEATHER), richPool());

		assertThat(categoriesOf(baseline.afterItems())).contains(PlaceCategory.TRAIL, PlaceCategory.SIGHTSEEING);
		assertThat(indoor.afterItems()).isNotEmpty();
		assertThat(categoriesOf(indoor.afterItems())).doesNotContain(PlaceCategory.TRAIL, PlaceCategory.SIGHTSEEING);
		assertThat(categoriesOf(indoor.afterItems())).contains(PlaceCategory.FOOD);
	}

	@Test
	@DisplayName("AC-RP-U5 후보가 TRAIL·SIGHTSEEING 뿐이면 WEATHER 로 제외하지 않고 그대로 계획된다(오류 아님)")
	void weatherKeepsOutdoorCandidatesWhenNothingElseExists() {
		List<PlaceCandidateDto> outdoorOnly = List.of(ReplanFixtures.trailNormal(), ReplanFixtures.sight());

		ReplanPlan indoor = planFull(codes(ReplanReason.WEATHER), outdoorOnly);

		assertThat(categoriesOf(indoor.afterItems())).containsExactly(PlaceCategory.TRAIL, PlaceCategory.SIGHTSEEING);
	}

	@Test
	@DisplayName("AC-RP-U6 복합(REDUCE_WALK+ADD_REST+PREFER_TRANSIT): 세 조정이 모두 반영되고 변경 이유는 3문장(선언 순서)이다")
	void combinedReasonsApplyAllAdjustments() {
		travel.publicTransportExtraMin(5);

		ReplanPlan plan = planFull(codes(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST,
				ReplanReason.PREFER_TRANSIT), richPool());

		assertThat(refIdsOf(plan.afterItems())).contains(TRAIL_E_ID).doesNotContain(TRAIL_N_ID);
		assertThat(travel.calls().get(0).transport()).isEqualTo(TransportType.PUBLIC_TRANSPORT);
		for (int index = 0; index + 1 < plan.afterItems().size(); index++) {
			assertThat(gapMinutes(plan.afterItems().get(index), plan.afterItems().get(index + 1))).isEqualTo(30);
		}
		assertThat(plan.reasonText()).isEqualTo(String.join(" ", TEXT_REDUCE_WALK, TEXT_ADD_REST,
				TEXT_PREFER_TRANSIT));
		assertThat(plan.codes()).containsExactly(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST,
				ReplanReason.PREFER_TRANSIT);
	}

	// =====================================================================
	// 동결 구간 · 휴식 관계식 · 완료 장소 (실제 엔진)
	// =====================================================================

	@Test
	@DisplayName("AC-RP-F1 완료한 장소는 후보 풀에 높은 점수로 들어 있어도 새 구간·이동시간 후보에 다시 나오지 않는다")
	void completedPlacesNeverReappear() {
		ReplanPlan plan = planFrozen(session(), codes(ReplanReason.DELAY), ReplanFixtures.poolWithFrozenPlaces());

		List<Long> frozenRefs = List.of(EditFixtures.spot(1).placeRefId(), EditFixtures.spot(2).placeRefId());
		assertThat(refIdsOf(newItemsOf(plan, 2))).doesNotContainAnyElementsOf(frozenRefs).isNotEmpty();
		List<PlaceCandidateDto> sent = travel.calls().get(0).candidates();
		assertThat(sent.stream().map(PlaceCandidateDto::placeRefId).filter(frozenRefs::contains).toList())
				.as("동결 장소는 보조 지점(마지막 동결 항목)으로 한 번만 나온다")
				.containsExactly(EditFixtures.spot(2).placeRefId());
	}

	@Test
	@DisplayName("AC-RP-F2 실제 엔진: 동결 구간(1·2번)은 저장 그대로이고 새 구간이 currentTime 이후에 이어진다")
	void frozenPrefixSurvivesRealEngine() {
		ReplanPlan plan = planFrozen(session(), codes(ReplanReason.DELAY), ReplanFixtures.poolWithFrozenPlaces());

		assertThat(plan.afterItems().subList(0, 1)).isEqualTo(plan.beforeItems().subList(0, 1));
		JourneyItemResponseDto boundary = plan.afterItems().get(1);
		assertThat(boundary.itemId()).isEqualTo(102L);
		assertThat(boundary.arrivalTime()).isEqualTo(plan.beforeItems().get(1).arrivalTime());
		assertThat(boundary.departureTime()).isEqualTo(plan.beforeItems().get(1).departureTime());
		assertThat(newItemsOf(plan, 2)).isNotEmpty();
		assertThat(newItemsOf(plan, 2).get(0).arrivalTime()).isAfterOrEqualTo(at(CURRENT_11_10));
		assertThat(plan.commit().firstChangedIndex()).isEqualTo(2);
	}

	@Test
	@DisplayName("AC-RP-F9 restMin=30 인 새 구간: 인접 쌍 휴식 30, 첫 새 항목 앞·귀가 앞에는 휴식 없음, 연결 지점 간격은 휴식이 아니라 0 이상")
	void restRelationHoldsInsideNewSegmentWithFrozenPrefix() {
		SessionCondition often = session(WalkLevel.NORMAL, RestLevel.OFTEN,
				LocalTime.of(18, 0));

		ReplanPlan plan = planFrozen(often, codes(ReplanReason.DELAY), ReplanFixtures.poolWithFrozenPlaces());

		List<JourneyItemResponseDto> added = newItemsOf(plan, 2);
		assertThat(added).hasSizeGreaterThanOrEqualTo(2);
		for (int index = 0; index + 1 < added.size(); index++) {
			assertThat(gapMinutes(added.get(index), added.get(index + 1))).isEqualTo(30);
		}
		int originLeg = plan.afterTiming().originTravelMin();
		assertThat(originLeg).as("동결 구간이 있으면 출발 이동은 저장값").isEqualTo(frozenScenario().originTravelMin());
		JourneyItemResponseDto firstNew = added.get(0);
		JourneyItemResponseDto boundary = plan.afterItems().get(1);
		int currentToFirst = travel.legOf(CURRENT_POINT, new GeoPointDto(firstNew.lat(), firstNew.lng()),
				TransportType.PRIVATE_CAR).durationMin();
		assertThat(firstNew.arrivalTime()).isEqualTo(at(CURRENT_11_10).plusMinutes(currentToFirst));
		assertThat(gapMinutes(boundary, firstNew)).isGreaterThanOrEqualTo(0).isNotEqualTo(30);
		JourneyItemResponseDto last = added.get(added.size() - 1);
		assertThat(Duration.between(last.departureTime(), plan.afterTiming().returnArrivalTime()).toMinutes())
				.isEqualTo((long) plan.afterTiming().returnTravelMin());
	}

	@Test
	@DisplayName("AC-RP-F9 전체 재계획에서도 첫 새 항목 도착 = currentTime + 출발 이동, 귀가 도착 = 마지막 출발 + 귀가 이동")
	void restRelationHoldsForFullReplan() {
		ReplanPlan plan = planFull(session(WalkLevel.NORMAL, RestLevel.OFTEN, LocalTime.of(18, 0)),
				codes(ReplanReason.DELAY), richPool());

		List<JourneyItemResponseDto> items = plan.afterItems();
		assertThat(items.get(0).arrivalTime()).isEqualTo(at("09:00").plusMinutes(plan.afterTiming().originTravelMin()));
		for (int index = 0; index + 1 < items.size(); index++) {
			assertThat(gapMinutes(items.get(index), items.get(index + 1))).isEqualTo(30);
		}
		JourneyItemResponseDto last = items.get(items.size() - 1);
		assertThat(plan.afterTiming().returnArrivalTime())
				.isEqualTo(last.departureTime().plusMinutes(plan.afterTiming().returnTravelMin()));
	}

	@Test
	@DisplayName("AC-RP-F10 현재 위치 ≠ 출발지여도 귀가 이동은 마지막 새 항목 → 출발지(journey.origin) 값이고 IllegalStateException 이 없다")
	void returnLegGoesToTheJourneyOrigin() {
		ReplanPlan plan = planFull(codes(ReplanReason.DELAY), richPool());

		JourneyItemResponseDto last = plan.afterItems().get(plan.afterItems().size() - 1);
		int expected = travel.legOf(new GeoPointDto(last.lat(), last.lng()), EditFixtures.ORIGIN,
				TransportType.PRIVATE_CAR).durationMin();
		assertThat(plan.afterTiming().returnTravelMin()).isEqualTo(expected);
		assertThat(travel.callCount()).isEqualTo(1);
	}

	@Test
	@DisplayName("AC-RP-F12 1·3번만 완료(2번 건너뜀): 실제 엔진에서도 1~3번 장소가 새 구간에 다시 나오지 않는다")
	void skippedItemIsNotRecommendedAgain() {
		EditScenario scenario = EditFixtures.scenario().completed(1, 3).build();
		List<PlaceCandidateDto> pool = List.of(EditFixtures.spot(2).candidate(0.99), EditFixtures.spot(1).candidate(0.98),
				EditFixtures.spot(3).candidate(0.97), ReplanFixtures.experience());
		search.respondWith(pool);

		ReplanPlan plan = planner.plan(context(scenario, session(), codes(ReplanReason.DELAY), at("12:00")));

		assertThat(plan.afterItems()).hasSize(4);
		assertThat(refIdsOf(plan.afterItems()).subList(0, 3)).containsExactly(EditFixtures.spot(1).placeRefId(),
				EditFixtures.spot(2).placeRefId(), EditFixtures.spot(3).placeRefId());
		assertThat(plan.afterItems().get(3).placeRefId()).isEqualTo(EXPERIENCE_ID);
	}

	@Test
	@DisplayName("AC-RP-F11 모든 항목이 완료되고 새 후보가 없으면(동결 장소뿐) 400 NO_CANDIDATE 다")
	void allCompletedWithoutNewCandidatesIsRejected() {
		EditScenario scenario = EditFixtures.scenario().completed(1, 2, 3, 4, 5).build();
		search.respondWith(List.of(EditFixtures.spot(1).candidate(), EditFixtures.spot(5).candidate()));

		assertBusiness(() -> planner.plan(context(scenario, session(), codes(ReplanReason.DELAY), at("13:40"))),
				ErrorCode.INVALID_REQUEST, MSG_NO_CANDIDATE);
	}

	// =====================================================================
	// 마감 · 오류 (실제 엔진)
	// =====================================================================

	@Test
	@DisplayName("AC-RP-K3 currentTime 이 가용 종료(18:00)에 가까워 어떤 후보도 귀가 마감을 지킬 수 없으면 400 MSG_NO_FIT 이다(NO_CANDIDATE 와 구분)")
	void nothingFitsBeforeAvailableEnd() {
		search.respondWith(richPool());

		assertBusiness(() -> planner.plan(context(fullReplanScenario(), session(), codes(ReplanReason.DELAY),
				at("17:50"))), ErrorCode.INVALID_REQUEST, MSG_NO_FIT);
		assertThat(MSG_NO_FIT).isNotEqualTo(MSG_NO_CANDIDATE);
	}

	@Test
	@DisplayName("AC-RP-K4 귀가 도착 == 가용 종료(10:00)이면 슬롯이 있고, 1분 늦으면(가용 종료 09:59) MSG_NO_FIT 이다")
	void deadlineBoundary() {
		search.respondWith(List.of(ReplanFixtures.sight()));
		SessionCondition exact = session(WalkLevel.NORMAL, null, LocalTime.of(10, 0));
		SessionCondition oneMinuteShort = session(WalkLevel.NORMAL, null,
				LocalTime.of(9, 59));

		ReplanPlan fits = planner.plan(context(fullReplanScenario(), exact, codes(ReplanReason.DELAY), at("09:00")));

		assertThat(fits.afterItems()).hasSize(1);
		assertThat(fits.afterTiming().returnArrivalTime()).isEqualTo(at("10:00"));
		assertBusiness(() -> planner.plan(context(fullReplanScenario(), oneMinuteShort, codes(ReplanReason.DELAY),
				at("09:00"))), ErrorCode.INVALID_REQUEST, MSG_NO_FIT);
	}

	@Test
	@DisplayName("AC-RP-K7 행렬에 필요한 구간이 없으면 IllegalStateException 이고 메시지에 좌표가 없다")
	void missingLegIsIllegalStateWithoutCoordinates() {
		List<PlaceCandidateDto> pool = List.of(ReplanFixtures.food(), ReplanFixtures.sight());
		travel.omitLeg(ReplanFixtures.food().point(), ReplanFixtures.sight().point());
		search.respondWith(pool);

		assertThatThrownBy(() -> planner.plan(context(fullReplanScenario(), session(), codes(ReplanReason.DELAY),
				at("09:00")))).isInstanceOf(IllegalStateException.class)
				.satisfies(error -> assertThat(error.getMessage()).doesNotContain("35.").doesNotContain("36.")
						.doesNotContain("127.").doesNotContain("128."));
	}

	@Test
	@DisplayName("AC-RP-K7 ROUTE_CALL_FAILED 는 그대로 전파된다(실제 엔진 경로)")
	void routeFailurePropagatesWithRealEngine() {
		BusinessException failure = new BusinessException(ErrorCode.ROUTE_CALL_FAILED);
		search.respondWith(richPool());
		travel.failWith(failure);

		assertThatThrownBy(() -> planner.plan(context(fullReplanScenario(), session(), codes(ReplanReason.DELAY),
				at("09:00")))).isSameAs(failure);
	}

	// =====================================================================
	// 결정론 · 순수성 · 시각 산술 (AC-RP-P6·T3)
	// =====================================================================

	@Test
	@DisplayName("AC-RP-P6 같은 컨텍스트로 두 번(새로 만든 같은 값 포함) 계산하면 결과가 equals 이다")
	void planningIsDeterministic() {
		search.respondWith(ReplanFixtures.poolWithFrozenPlaces());

		ReplanPlan first = planner.plan(context(frozenScenario(), session(), codes(ReplanReason.ADD_REST),
				at(CURRENT_11_10)));
		ReplanPlan second = planner.plan(context(frozenScenario(), session(), codes(ReplanReason.ADD_REST),
				at(CURRENT_11_10)));

		assertThat(second).isEqualTo(first);
		assertThat(first.afterItems()).hasSizeGreaterThan(2);
	}

	@Test
	@DisplayName("계산은 입력 컨텍스트(저장된 일정)를 바꾸지 않고 beforeItems 는 저장된 전체 일정이다")
	void inputIsNotMutated() {
		EditScenario scenario = frozenScenario();
		JourneyEditBase base = scenario.base();
		search.respondWith(ReplanFixtures.poolWithFrozenPlaces());

		ReplanPlan plan = planner.plan(new ReplanContext(base, session(), null, codes(ReplanReason.DELAY), null,
				at(CURRENT_11_10), CURRENT_POINT));

		assertThat(base.journey()).isEqualTo(scenario.response());
		assertThat(plan.beforeItems()).isEqualTo(scenario.response().items());
		assertThat(plan.beforeTiming()).isEqualTo(scenario.response().timing());
		assertThat(plan.commit().baseFingerprint()).isEqualTo(base.fingerprint());
	}

	@Test
	@DisplayName("AC-RP-T3 새 시각은 currentTime + 이동 + 휴식 + 체류의 분 단위 합이고 초 이하는 0 이다(+09:00)")
	void timesAreWholeMinuteArithmetic() {
		ReplanPlan plan = planFrozen(session(WalkLevel.NORMAL, RestLevel.BASIC, LocalTime.of(18, 0)),
				codes(ReplanReason.DELAY), ReplanFixtures.poolWithFrozenPlaces());

		List<JourneyItemResponseDto> added = newItemsOf(plan, 2);
		Set<Integer> offsets = new HashSet<>();
		for (JourneyItemResponseDto item : added) {
			assertThat(item.arrivalTime().getSecond()).isZero();
			assertThat(item.arrivalTime().getNano()).isZero();
			assertThat(item.departureTime().getSecond()).isZero();
			offsets.add(item.arrivalTime().getOffset().getTotalSeconds());
			assertThat(Duration.between(item.arrivalTime(), item.departureTime()).toMinutes())
					.isEqualTo((long) item.durationMin());
		}
		assertThat(offsets).containsExactly(ZoneOffset.ofHours(9).getTotalSeconds());
		assertThat(plan.afterTiming().returnArrivalTime().getOffset()).isEqualTo(ZoneOffset.ofHours(9));
		JourneyItemResponseDto first = added.get(0);
		JourneyItemResponseDto second = added.get(1);
		assertThat(second.arrivalTime()).isEqualTo(first.departureTime().plusMinutes(first.travelTimeToNextMin() + 15));
	}
}
