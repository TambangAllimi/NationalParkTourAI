package com.npjourney.journey.replan;

import static com.npjourney.journey.replan.ReplanFixtures.MSG_NO_FIT;
import static com.npjourney.journey.replan.ReplanFixtures.at;
import static com.npjourney.journey.replan.ReplanFixtures.context;
import static com.npjourney.journey.replan.ReplanFixtures.session;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.integration.EditFixtures;
import com.npjourney.journey.integration.EditFixtures.EditScenario;
import com.npjourney.journey.replan.ReplanPortStubs.StubCandidateSearch;
import com.npjourney.journey.replan.ReplanPortStubs.StubTravelTimeService;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * 알려진 설계 쟁점(사용자 확정 2026-10-16, 규칙 (2) 유지)을 실제 JourneyEngine 으로 고정한다.
 * 카테고리 틀(트레일·식사·관광·체험)이 모두 고정 슬롯으로 채워진 일정은 후보가 남아 있어도 새 슬롯이 0개이고
 * 400 MSG_NO_FIT 이다. 틀에 빈 카테고리(COMMERCIAL)가 남아 있고 후보가 있으면 새 구간이 뒤에 이어진다.
 * 기존 테스트(목 엔진 F11)는 후자만 보므로 이 파일이 전자를 실제 엔진으로 확인한다. Spring 없음.
 */
@DisplayName("ReplanPlanner 실제 엔진: 모든 카테고리가 동결된 일정의 재계획 (AC-RP-F11)")
class ReplanAllCategoriesFrozenRealEngineTest {

	private static final String AFTER_LAST_FROZEN = "13:40";

	private final StubCandidateSearch search = new StubCandidateSearch();
	private final StubTravelTimeService travel = new StubTravelTimeService();
	private final ReplanPlanner planner = new ReplanPlanner(search, travel, ReplanFixtures.realEngine());

	/** 동결 장소(1~5번)와 겹치지 않는, 이미 채워진 카테고리(TRAIL·FOOD·SIGHTSEEING·EXPERIENCE)의 후보뿐인 풀. */
	private static List<PlaceCandidateDto> poolInCoveredCategoriesOnly() {
		return List.of(ReplanFixtures.trailNormal(), ReplanFixtures.trailEasy(), ReplanFixtures.food(),
				ReplanFixtures.sight(), ReplanFixtures.sightAlt(), ReplanFixtures.experience());
	}

	@Test
	@DisplayName("AC-RP-F11 5곳 전부 완료 + 후보가 채워진 카테고리뿐이면 후보가 남아 있어도 400 MSG_NO_FIT 이다(규칙 (2) 유지)")
	void allCategoriesFrozenWithCandidatesLeftIsNoFit() {
		EditScenario scenario = EditFixtures.scenario().completed(1, 2, 3, 4, 5).build();
		search.respondWith(poolInCoveredCategoriesOnly());

		assertThatThrownBy(() -> planner.plan(
				context(scenario, session(), List.of(ReplanReason.DELAY), at(AFTER_LAST_FROZEN))))
				.isInstanceOfSatisfying(BusinessException.class, error -> {
					assertThat(error.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST);
					assertThat(error.getMessage()).isEqualTo(MSG_NO_FIT);
				});

		assertThat(search.callCount()).as("후보가 비어서가 아니라 엔진이 빈 타임라인을 돌려준 것이다(검색 1회, 이동시간 1회)")
				.isEqualTo(1);
		assertThat(travel.callCount()).isEqualTo(1);
	}

	@Test
	@DisplayName("AC-RP-F11 대조: 같은 일정·같은 풀에 틀의 빈 카테고리(COMMERCIAL) 후보가 하나 더 있으면 새 구간이 5번 뒤에 이어진다")
	void emptyFrameCategoryWithCandidateAppendsNewSegment() {
		EditScenario scenario = EditFixtures.scenario().completed(1, 2, 3, 4, 5).build();
		PlaceCandidateDto commercial = ReplanFixtures.candidate(920_007L, PlaceType.LOCAL_POI,
				PlaceCategory.COMMERCIAL, null, 0.5, 30, null, 7);
		List<PlaceCandidateDto> pool = new java.util.ArrayList<>(poolInCoveredCategoriesOnly());
		pool.add(commercial);
		search.respondWith(pool);

		ReplanPlan plan = planner.plan(
				context(scenario, session(), List.of(ReplanReason.DELAY), at(AFTER_LAST_FROZEN)));

		assertThat(plan.commit().firstChangedIndex()).isEqualTo(5);
		assertThat(plan.afterItems()).hasSize(6);
		assertThat(plan.afterItems().get(5).placeRefId()).isEqualTo(commercial.placeRefId());
		assertThat(plan.afterItems().get(5).itemId()).isNull();
		assertThat(plan.afterItems().get(5).seqNo()).isEqualTo(6);
	}
}
