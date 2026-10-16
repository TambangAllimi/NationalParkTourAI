package com.npjourney.journey.replan;

import static com.npjourney.journey.replan.ReplanFixtures.MSG_NO_TIMING;
import static com.npjourney.journey.replan.ReplanFixtures.at;
import static com.npjourney.journey.replan.ReplanFixtures.session;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.JourneyEditBase;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneyTimingDto;
import com.npjourney.journey.integration.EditFixtures;
import com.npjourney.journey.integration.EditFixtures.EditScenario;
import com.npjourney.journey.replan.ReplanPortStubs.StubCandidateSearch;
import com.npjourney.journey.replan.ReplanPortStubs.StubTravelTimeService;
import com.npjourney.pipeline.engine.JourneyEngine;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.Mockito;

/**
 * AC-RP-K6 의 부분 변형(출발지만·귀가 도착만·항목 시각만 NULL)과 K7 의 연결 구간 누락을 확인한다.
 * 기존 테스트는 timing 전체가 없는 경우와 출발 정보 전체가 NULL 인 통합 픽스처만 본다. Spring 없음.
 */
@DisplayName("ReplanPlanner 정보 누락 변형 (AC-RP-K6·K7, Spring 없음)")
class ReplanPlannerMissingInfoTest {

	private final StubCandidateSearch search = new StubCandidateSearch().respondWith(ReplanFixtures.richPool());
	private final StubTravelTimeService travel = new StubTravelTimeService();
	private final JourneyEngine engine = Mockito.mock(JourneyEngine.class);
	private final ReplanPlanner planner = new ReplanPlanner(search, travel, engine);

	private static JourneyResponseDto withOrigin(JourneyResponseDto j, JourneyTimingDto timing, boolean dropOrigin,
			List<JourneyItemResponseDto> items) {
		return new JourneyResponseDto(j.journeyId(), j.title(), j.region(), j.status(), j.durationType(),
				j.transport(), j.startDate(), items, dropOrigin ? null : j.origin(), timing, j.segments(),
				j.routeEstimated(), j.reasonStatus(), j.memo(), j.mapRoute(), j.createdAt(), j.updatedAt());
	}

	private static ReplanContext contextOf(JourneyResponseDto journey, String sessionId) {
		return new ReplanContext(new JourneyEditBase(journey, sessionId), session(), null,
				List.of(ReplanReason.DELAY), null, at("09:00"), ReplanFixtures.CURRENT_POINT);
	}

	private void assertRejectedBeforeAnyPort(JourneyResponseDto journey, String sessionId) {
		assertThatThrownBy(() -> planner.plan(contextOf(journey, sessionId)))
				.isInstanceOfSatisfying(BusinessException.class, error -> {
					assertThat(error.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST);
					assertThat(error.getMessage()).isEqualTo(MSG_NO_TIMING);
				});
		assertThat(search.callCount()).isZero();
		assertThat(travel.callCount()).isZero();
		Mockito.verifyNoInteractions(engine);
	}

	@Test
	@DisplayName("AC-RP-K6 timing 은 있으나 출발지(origin)가 없으면 400 MSG_NO_TIMING 이고 포트·엔진을 부르지 않는다")
	void missingOriginIsRejected() {
		EditScenario scenario = EditFixtures.scenario().build();
		JourneyResponseDto journey = scenario.base().journey();

		assertRejectedBeforeAnyPort(withOrigin(journey, journey.timing(), true, journey.items()),
				scenario.base().sessionId());
	}

	@Test
	@DisplayName("AC-RP-K6 귀가 도착 시각(returnArrivalTime)이 없으면 400 MSG_NO_TIMING 이다")
	void missingReturnArrivalIsRejected() {
		EditScenario scenario = EditFixtures.scenario().build();
		JourneyResponseDto journey = scenario.base().journey();
		JourneyTimingDto t = journey.timing();
		JourneyTimingDto noReturn = new JourneyTimingDto(t.departureTime(), t.originTravelMin(),
				t.originTravelEstimated(), t.returnTravelMin(), t.returnTravelEstimated(), null);

		assertRejectedBeforeAnyPort(withOrigin(journey, noReturn, false, journey.items()),
				scenario.base().sessionId());
	}

	@Test
	@DisplayName("AC-RP-K6 항목의 도착·출발 시각이 하나라도 NULL 이면 400 MSG_NO_TIMING 이다(도착 NULL, 출발 NULL 각각)")
	void missingItemTimesAreRejected() {
		EditScenario scenario = EditFixtures.scenario().build();
		JourneyResponseDto journey = scenario.base().journey();
		JourneyItemResponseDto first = journey.items().get(0);

		for (boolean arrivalMissing : new boolean[] { true, false }) {
			JourneyItemResponseDto broken = new JourneyItemResponseDto(first.itemId(), first.seqNo(),
					first.placeType(), first.placeRefId(), first.placeName(), first.category(), first.lat(),
					first.lng(), arrivalMissing ? null : first.arrivalTime(),
					arrivalMissing ? first.departureTime() : null, first.durationMin(), first.travelTimeToNextMin(),
					first.travelEstimated(), first.completed(), first.recommendReason(), first.source(),
					first.sourceUrl(), first.addedVia());
			List<JourneyItemResponseDto> items = new ArrayList<>(journey.items());
			items.set(0, broken);

			assertRejectedBeforeAnyPort(withOrigin(journey, journey.timing(), false, items),
					scenario.base().sessionId());
		}
	}

	@Test
	@DisplayName("AC-RP-K7 마지막 동결 항목 → 새 첫 항목 구간이 행렬에 없으면 IllegalStateException 이고 메시지에 좌표가 없다")
	void missingBoundaryLegIsIllegalStateWithoutCoordinates() {
		StubCandidateSearch boundarySearch = new StubCandidateSearch().respondWith(List.of(ReplanFixtures.sight()));
		StubTravelTimeService boundaryTravel = new StubTravelTimeService()
				.omitLeg(EditFixtures.spot(2).point(), ReplanFixtures.sight().point());
		ReplanPlanner realPlanner = new ReplanPlanner(boundarySearch, boundaryTravel, ReplanFixtures.realEngine());
		EditScenario scenario = EditFixtures.scenario().completed(1, 2).build();

		assertThatThrownBy(() -> realPlanner.plan(ReplanFixtures.context(scenario, session(),
				List.of(ReplanReason.DELAY), at("11:10")))).isInstanceOf(IllegalStateException.class)
				.satisfies(error -> assertThat(error.getMessage()).doesNotContain("35.").doesNotContain("36.")
						.doesNotContain("127.").doesNotContain("128."));
	}
}
