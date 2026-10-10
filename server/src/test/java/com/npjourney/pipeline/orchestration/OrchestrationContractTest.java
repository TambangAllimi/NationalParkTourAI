package com.npjourney.pipeline.orchestration;

import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.USER_ID;
import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.session;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.ParkName;
import com.npjourney.journey.entity.Journey;
import com.npjourney.pipeline.contract.PortContractAssertions;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.engine.JourneyEngine;
import com.npjourney.pipeline.engine.StayTimePolicy;
import com.npjourney.pipeline.engine.StayTimeProperties;
import com.npjourney.pipeline.fake.FakeCandidateSearch;
import com.npjourney.pipeline.fake.FakeGeocodeClient;
import com.npjourney.pipeline.fake.FakeRatingWeightProvider;
import com.npjourney.pipeline.fake.FakeTravelTimeService;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.user.repository.UserProfileRepository;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * 연결 지점 계약 테스트(TODO-01 3주차). Spring 없이 Fake 를 직접 new 해서 PlanInputAssembler → Step C → 실제 JourneyEngine →
 * JourneyAssembler 가 이어지는지 확인한다. ③④ 실제 구현체가 합류해도 같은 불변식을 쓴다.
 */
@DisplayName("orchestration 합성 계약 (Fake 직접 new, Spring 없음)")
class OrchestrationContractTest {

	private static final GeoPointDto JEONJU = OrchestrationFixtures.JEONJU;

	private final UserProfileRepository profiles = mock(UserProfileRepository.class);
	private final PlanInputAssembler assembler = new PlanInputAssembler(
			OrchestrationFixtures.clockAt("2026-10-09T03:00:00Z"), new FakeGeocodeClient(), profiles);
	private final FakeTravelTimeService travelTimeService = new FakeTravelTimeService();
	private final JourneyEngine engine = new JourneyEngine(new FakeRatingWeightProvider(),
			new StayTimePolicy(StayTimeProperties.defaults()));

	static Stream<Arguments> regionAndOriginCases() {
		return Stream.of(
				Arguments.of(ParkName.NAEJANGSAN, true),
				Arguments.of(ParkName.NAEJANGSAN, false),
				Arguments.of(ParkName.DEOGYUSAN, true),
				Arguments.of(ParkName.DEOGYUSAN, false));
	}

	private SessionCondition sessionOf(ParkName region, boolean hasCoordinates) {
		return hasCoordinates
				? session().region(region).build()
				: session().region(region).departure(null, null).build();
	}

	private AssembledPlanInput assemble(SessionCondition session, List<PlaceCandidateDto> candidates) {
		given(profiles.findById(USER_ID)).willReturn(Optional.empty());
		return assembler.assemble(session, USER_ID, assembler.resolveWindow(session), candidates);
	}

	@ParameterizedTest(name = "[{index}] {0}, 세션 좌표 있음={1}")
	@MethodSource("regionAndOriginCases")
	@DisplayName("AC-Q1 두 권역 × (세션 좌표 | 대표 좌표) → 행렬 완전, 엔진 슬롯 3개, returnArrival ≤ endTime, 조립 항목 3개")
	void assemblerMatrixEngineAndJourneyAssemblerConnect(ParkName region, boolean hasCoordinates) {
		SessionCondition session = sessionOf(region, hasCoordinates);
		List<PlaceCandidateDto> candidates = new FakeCandidateSearch().search(session).candidates();
		ScheduleWindow window = assembler.resolveWindow(session);
		AssembledPlanInput plan = assemble(session, candidates);

		TravelTimeMatrix matrix = travelTimeService.buildMatrix(plan.input().origin(), plan.input().candidates(),
				plan.input().transport());
		PortContractAssertions.assertMatrixComplete(plan.input().origin(), plan.input().candidates(), matrix);
		TimelineDto timeline = engine.plan(plan.input(), matrix);
		Journey journey = new JourneyAssembler().assemble(session, window, plan, timeline);

		assertThat(timeline.slots()).hasSize(3);
		assertThat(timeline.returnArrival()).isBeforeOrEqualTo(plan.input().endTime());
		assertThat(journey.getItems()).hasSize(3);
		assertThat(plan.input().origin()).isEqualTo(hasCoordinates ? JEONJU : RegionAnchors.pointOf(region));
	}

	@Test
	@DisplayName("AC-Q2 같은 후보로 빈 행렬을 주면 JourneyEngine.plan 이 IllegalStateException (Orchestrator 가 삼키지 않는다 — C8 근거)")
	void emptyMatrixFailsEngine() {
		SessionCondition session = sessionOf(ParkName.NAEJANGSAN, true);
		List<PlaceCandidateDto> candidates = new FakeCandidateSearch().search(session).candidates();
		AssembledPlanInput plan = assemble(session, candidates);

		assertThatThrownBy(() -> engine.plan(plan.input(), TravelTimeMatrix.empty()))
				.isInstanceOf(IllegalStateException.class);
	}
}
