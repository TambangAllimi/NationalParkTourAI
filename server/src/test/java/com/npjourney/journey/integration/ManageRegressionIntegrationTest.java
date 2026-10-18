package com.npjourney.journey.integration;

import static com.npjourney.journey.integration.EditFixtures.spot;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.journey.integration.EditFixtures.InsertedJourney;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;

/**
 * 진행중 제한이 JRN-04 시작 전이 한 곳에만 있음을 확인하는 회귀(AC-MG-L11)와, 편집·재계획·항목 완료 토글이 종료 이벤트를
 * 만들지 않는다는 확인(AC-MG-E3 중 JRN-04 밖의 동작). 진행중 Journey 를 2개 가진 사용자(JDBC 로 만든 기존 데이터)로
 * 편집(EDT-01/02/04/07)·재계획(EDT-05/06)·live(JRN-06)·메모(JRN-05)·목록(JRN-03)을 호출한다.
 */
@DisplayName("진행중 2개 사용자의 다른 API 회귀 (통합: 제한은 JRN-04 시작 전이에만 있다)")
class ManageRegressionIntegrationTest extends ManageIntegrationSupport {

	/** 진행중 Journey 2개를 가진 사용자. 첫 Journey 는 1·2번 완료, 둘째는 완료 없음. */
	private record RunningPair(EditCase first, InsertedJourney second) {

		Caller owner() {
			return first.owner();
		}
	}

	private RunningPair runningPair() throws Exception {
		EditCase first = newReplanCase(EditFixtures.scenario().status(JourneyStatus.IN_PROGRESS).completed(1, 2));
		InsertedJourney second = EditFixtures.scenario().status(JourneyStatus.IN_PROGRESS)
				.owner(first.owner().userId()).session(first.sessionId()).build().insertInto(fixtures);
		assertThat(countJourneysWithStatus(first.owner().userId(), LABEL_IN_PROGRESS)).as("전제: 진행중 2개").isEqualTo(2);
		return new RunningPair(first, second);
	}

	private void assertStillTwoRunningAndNoCompletedEvents(RunningPair pair) {
		assertThat(countJourneysWithStatus(pair.owner().userId(), LABEL_IN_PROGRESS)).isEqualTo(2);
		assertThat(eventRows(pair.first().id(), JOURNEY_COMPLETED)).isEmpty();
		assertThat(eventRows(pair.second().id(), JOURNEY_COMPLETED)).isEmpty();
	}

	@Test
	@DisplayName("AC-MG-L11 목록(JRN-03)은 진행중 2개를 모두 돌려준다")
	void listShowsBothRunningJourneys() throws Exception {
		RunningPair pair = runningPair();

		JsonNode list = ApiJson.successData(listJourneys(pair.owner().token(), null, "IN_PROGRESS"), 200);

		assertThat(list.valueStream().map(item -> item.get("journeyId").stringValue()).toList())
				.containsExactlyInAnyOrder(pair.first().id(), pair.second().id());
		assertStillTwoRunningAndNoCompletedEvents(pair);
	}

	@Test
	@DisplayName("AC-MG-L11 메모(JRN-05)는 진행중 2개 모두에서 200 이다")
	void memoWorksOnBothRunningJourneys() throws Exception {
		RunningPair pair = runningPair();

		ApiJson.successData(putMemoText(pair.owner().token(), pair.first().id(), "첫째 메모"), 200);
		ApiJson.successData(putMemoText(pair.owner().token(), pair.second().id(), "둘째 메모"), 200);

		assertStillTwoRunningAndNoCompletedEvents(pair);
	}

	@Test
	@DisplayName("AC-MG-L11·E3 편집 미리보기·적용(EDT-01/02)과 항목 완료 토글(EDT-04/07)은 진행중 2개 사용자에게도 평소처럼 200 이고 종료 이벤트를 만들지 않는다")
	void editAndItemToggleWorkWithTwoRunningJourneys() throws Exception {
		RunningPair pair = runningPair();
		String token = pair.owner().token();

		ApiJson.successData(previewEdit(token, pair.first().id(), ops(removeOp(pair.first().itemId(5)))), 200);
		ApiJson.successData(applyEdit(token, pair.first().id(), ops(removeOp(pair.first().itemId(5)))), 200);
		ApiJson.successData(applyEdit(token, pair.second().id(), ops(replaceOp(pair.second().itemId(3), spot(6)))),
				200);
		ApiJson.successData(completeItem(token, pair.second().id(), pair.second().itemId(1)), 200);
		ApiJson.successData(uncompleteItem(token, pair.second().id(), pair.second().itemId(1)), 200);

		assertStillTwoRunningAndNoCompletedEvents(pair);
	}

	@Test
	@DisplayName("AC-MG-L11·E3 재계획 제안·확정(EDT-05/06)은 진행중 2개 사용자에게도 평소처럼 200 이고 종료 이벤트를 만들지 않는다")
	void replanWorksWithTwoRunningJourneys() throws Exception {
		RunningPair pair = runningPair();
		usePool(poolWithFrozenPlaces());

		JsonNode proposal = proposed(pair.first(), Req.of(ReplanReason.DELAY).at("11:10"));
		JsonNode confirmed = confirmed(pair.first(), Req.of(ReplanReason.DELAY).at("11:10"));

		assertThat(proposal.get("after").size()).isGreaterThan(2);
		assertThat(confirmed.get("items").size()).isGreaterThan(2);
		assertStillTwoRunningAndNoCompletedEvents(pair);
	}

	@Test
	@DisplayName("AC-MG-L11 live(JRN-06)는 진행중 2개 사용자의 어느 Journey 에서도 200 이다")
	void liveWorksForBothRunningJourneys() throws Exception {
		RunningPair pair = runningPair();
		String token = pair.owner().token();

		JsonNode firstLive = ApiJson.successData(getLive(token, pair.first().id()), 200);
		JsonNode secondLive = ApiJson.successData(getLive(token, pair.second().id()), 200);

		assertThat(List.of(firstLive.isObject(), secondLive.isObject())).containsOnly(true);
		assertStillTwoRunningAndNoCompletedEvents(pair);
	}
}
