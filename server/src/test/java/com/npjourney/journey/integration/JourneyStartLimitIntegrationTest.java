package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.service.JourneyService;
import java.util.UUID;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * JRN-04 진행중 Journey 1개 제한(AC-MG-L1·L2·L3·L7·L8·L9, 통합: 실제 Security·PostgreSQL). 동시성(L4~L6)은
 * {@link JourneyStartConcurrencyIntegrationTest}, 편집·재계획 등 다른 동작의 회귀(L11)는
 * {@link ManageRegressionIntegrationTest} 가 본다.
 */
@DisplayName("JRN-04 진행중 1개 제한 (통합: 실제 Security·PostgreSQL, 직접 삽입 픽스처)")
class JourneyStartLimitIntegrationTest extends ManageIntegrationSupport {

	private static final String ANOTHER_IN_PROGRESS = JourneyService.ANOTHER_IN_PROGRESS_MESSAGE;
	private static final String DEFAULT_MESSAGE = ErrorCode.INVALID_STATUS_TRANSITION.defaultMessage();

	private MvcResult start(Caller caller, UUID journeyId) throws Exception {
		return patchStatusTo(caller.token(), journeyId.toString(), "IN_PROGRESS");
	}

	private MvcResult complete(Caller caller, UUID journeyId) throws Exception {
		return patchStatusTo(caller.token(), journeyId.toString(), "COMPLETED");
	}

	private static void assertRejectedWithAnotherInProgress(MvcResult result) {
		JsonNode error = ApiJson.error(result, ErrorCode.INVALID_STATUS_TRANSITION);
		assertThat(error.get("message").stringValue()).isEqualTo(ANOTHER_IN_PROGRESS);
	}

	private static void assertRejectedWithDefaultMessage(MvcResult result) {
		JsonNode error = ApiJson.error(result, ErrorCode.INVALID_STATUS_TRANSITION);
		assertThat(error.get("message").stringValue()).isEqualTo(DEFAULT_MESSAGE);
	}

	// ---- L1 ----

	@Test
	@DisplayName("AC-MG-L1 사용자 A 의 Journey X 가 진행중이면 Y(계획중) 시작은 409 INVALID_STATUS_TRANSITION '이미 진행 중인 여행이 있습니다.' 이고 Y·X 모두 DB 불변이다")
	void secondStartIsRejectedWhileAnotherIsInProgress() throws Exception {
		Caller owner = newGuest();
		UUID x = insertJourney(owner.userId(), null, LABEL_IN_PROGRESS);
		UUID y = insertJourney(owner.userId(), null, LABEL_PLANNING);
		StatusSnapshot xBefore = snapshotOf(x);
		StatusSnapshot yBefore = snapshotOf(y);

		MvcResult result = start(owner, y);

		assertRejectedWithAnotherInProgress(result);
		assertThat(ANOTHER_IN_PROGRESS).isEqualTo("이미 진행 중인 여행이 있습니다.");
		assertThat(snapshotOf(y)).as("Y 는 계획중 그대로, updated_at 불변").isEqualTo(yBefore);
		assertThat(snapshotOf(x)).as("X 도 불변").isEqualTo(xBefore);
		assertThat(yBefore.status()).isEqualTo(LABEL_PLANNING);
	}

	// ---- L2 ----

	@Test
	@DisplayName("AC-MG-L2 진행중 X 가 있는 동안 Y 시작은 409 이고, X 를 COMPLETED 로 종료하면 제한이 풀려 Y 시작이 200 이다")
	void finishingTheRunningJourneyReleasesTheLimit() throws Exception {
		Caller owner = newGuest();
		UUID x = insertJourney(owner.userId(), null, LABEL_IN_PROGRESS);
		UUID y = insertJourney(owner.userId(), null, LABEL_PLANNING);

		assertRejectedWithAnotherInProgress(start(owner, y));
		ApiJson.successData(complete(owner, x), 200);
		JsonNode started = ApiJson.successData(start(owner, y), 200);

		assertThat(started.get("status").stringValue()).isEqualTo("IN_PROGRESS");
		assertThat(statusLabelOf(y)).isEqualTo(LABEL_IN_PROGRESS);
		assertThat(statusLabelOf(x)).isEqualTo(LABEL_COMPLETED);
	}

	@Test
	@DisplayName("AC-MG-L2 같은 사용자가 시작 → 종료 → 다음 Journey 시작을 API 로만 이어 해도 매번 200 이고 진행중은 항상 1개 이하다")
	void sequentialStartCompleteStartThroughApiOnly() throws Exception {
		Caller owner = newGuest();
		UUID first = insertJourney(owner.userId(), null, LABEL_PLANNING);
		UUID second = insertJourney(owner.userId(), null, LABEL_PLANNING);

		ApiJson.successData(start(owner, first), 200);
		assertThat(countJourneysWithStatus(owner.userId(), LABEL_IN_PROGRESS)).isEqualTo(1);
		assertRejectedWithAnotherInProgress(start(owner, second));
		ApiJson.successData(complete(owner, first), 200);
		ApiJson.successData(start(owner, second), 200);

		assertThat(countJourneysWithStatus(owner.userId(), LABEL_IN_PROGRESS)).isEqualTo(1);
		assertThat(countJourneysWithStatus(owner.userId(), LABEL_COMPLETED)).isEqualTo(1);
	}

	// ---- L3 ----

	@Test
	@DisplayName("AC-MG-L3 다른 사용자의 진행중은 영향이 없다: A 는 자신의 진행중 때문에 막히고 B 의 시작은 A 의 진행중과 무관하게 200 이다(반대도 같다)")
	void otherUsersInProgressDoesNotMatter() throws Exception {
		Caller userA = newGuest();
		Caller userB = newGuest();
		UUID aRunning = insertJourney(userA.userId(), null, LABEL_IN_PROGRESS);
		UUID aPlanned = insertJourney(userA.userId(), null, LABEL_PLANNING);
		UUID bPlanned = insertJourney(userB.userId(), null, LABEL_PLANNING);

		assertRejectedWithAnotherInProgress(start(userA, aPlanned));
		ApiJson.successData(start(userB, bPlanned), 200);

		assertThat(statusLabelOf(aRunning)).isEqualTo(LABEL_IN_PROGRESS);
		assertThat(statusLabelOf(aPlanned)).isEqualTo(LABEL_PLANNING);
		assertThat(statusLabelOf(bPlanned)).isEqualTo(LABEL_IN_PROGRESS);
	}

	@Test
	@DisplayName("AC-MG-L3 B 가 진행중이어도 A 의 시작은 200 이다(A 에게 진행중이 없을 때)")
	void otherUsersRunningJourneyDoesNotBlockMyStart() throws Exception {
		Caller userA = newGuest();
		Caller userB = newGuest();
		insertJourney(userB.userId(), null, LABEL_IN_PROGRESS);
		UUID aPlanned = insertJourney(userA.userId(), null, LABEL_PLANNING);
		UUID bSecond = insertJourney(userB.userId(), null, LABEL_PLANNING);

		ApiJson.successData(start(userA, aPlanned), 200);
		assertRejectedWithAnotherInProgress(start(userB, bSecond));

		assertThat(statusLabelOf(aPlanned)).isEqualTo(LABEL_IN_PROGRESS);
	}

	// ---- L7 ----

	@Test
	@DisplayName("AC-MG-L7 이미 진행중 2개인 기존 데이터: 하나를 종료해도 200(제한은 시작에만), 남은 진행중이 있는 동안 시작은 409, 둘 다 종료하면 시작 200, 기존 진행중 행은 임의로 바뀌지 않는다")
	void existingMultipleInProgressDataIsLeftAloneAndStillBlocksStarts() throws Exception {
		Caller owner = newGuest();
		UUID first = insertJourney(owner.userId(), null, LABEL_IN_PROGRESS);
		UUID second = insertJourney(owner.userId(), null, LABEL_IN_PROGRESS);
		UUID planned = insertJourney(owner.userId(), null, LABEL_PLANNING);
		StatusSnapshot secondBefore = snapshotOf(second);

		ApiJson.successData(complete(owner, first), 200);

		assertThat(statusLabelOf(first)).isEqualTo(LABEL_COMPLETED);
		assertThat(snapshotOf(second)).as("남은 기존 진행중 행은 서비스가 건드리지 않는다").isEqualTo(secondBefore);
		assertRejectedWithAnotherInProgress(start(owner, planned));

		ApiJson.successData(complete(owner, second), 200);
		ApiJson.successData(start(owner, planned), 200);

		assertThat(statusLabelOf(planned)).isEqualTo(LABEL_IN_PROGRESS);
	}

	// ---- L8 ----

	static Stream<Arguments> transitionsThatKeepTheDefaultMessage() {
		return Stream.of(
				Arguments.of("진행중 → 진행중", LABEL_IN_PROGRESS, "IN_PROGRESS"),
				Arguments.of("계획중 → 종료(건너뛰기)", LABEL_PLANNING, "COMPLETED"),
				Arguments.of("종료 → 진행중(역행)", LABEL_COMPLETED, "IN_PROGRESS"),
				Arguments.of("종료 → 계획중(역행)", LABEL_COMPLETED, "PLANNING"),
				Arguments.of("진행중 → 계획중(역행)", LABEL_IN_PROGRESS, "PLANNING"),
				Arguments.of("계획중 → 계획중", LABEL_PLANNING, "PLANNING"),
				Arguments.of("종료 → 종료", LABEL_COMPLETED, "COMPLETED"));
	}

	@ParameterizedTest(name = "[{index}] 다른 진행중이 있어도 {0} 은 기본 메시지 409")
	@MethodSource("transitionsThatKeepTheDefaultMessage")
	@DisplayName("AC-MG-L8 기존 7가지 위반 전이는 사용자에게 다른 진행중이 있어도 신규 메시지가 아니라 기본 메시지 '허용되지 않는 상태 변경입니다.' 409 이고 DB 는 불변이다")
	void existingViolationsKeepTheDefaultMessage(String description, String currentLabel, String requested)
			throws Exception {
		Caller owner = newGuest();
		insertJourney(owner.userId(), null, LABEL_IN_PROGRESS);
		UUID target = insertJourney(owner.userId(), null, currentLabel);
		StatusSnapshot before = snapshotOf(target);

		MvcResult result = patchStatusTo(owner.token(), target.toString(), requested);

		assertRejectedWithDefaultMessage(result);
		assertThat(snapshotOf(target)).isEqualTo(before);
	}

	@Test
	@DisplayName("AC-MG-L8 이미 진행중인 Journey 를 다시 시작(진행중 → 진행중)해도 자기 자신은 '다른 진행중' 이 아니므로 기본 메시지 409 이고 상태는 그대로다")
	void restartingTheRunningJourneyItselfIsADefaultMessageConflict() throws Exception {
		Caller owner = newGuest();
		UUID running = insertJourney(owner.userId(), null, LABEL_IN_PROGRESS);

		assertRejectedWithDefaultMessage(start(owner, running));

		assertThat(statusLabelOf(running)).isEqualTo(LABEL_IN_PROGRESS);
	}

	// ---- L9 ----

	@Test
	@DisplayName("AC-MG-L9 401(토큰 없음)은 진행중 제한 409 보다 앞선다")
	void unauthorizedComesFirst() throws Exception {
		Caller owner = newGuest();
		insertJourney(owner.userId(), null, LABEL_IN_PROGRESS);
		UUID planned = insertJourney(owner.userId(), null, LABEL_PLANNING);

		MvcResult result = patchStatusTo(null, planned.toString(), "IN_PROGRESS");

		ApiJson.errorWithDefaultMessage(result, ErrorCode.UNAUTHORIZED);
		assertThat(statusLabelOf(planned)).isEqualTo(LABEL_PLANNING);
	}

	@Test
	@DisplayName("AC-MG-L9 400(본문 DONE·경로 abc)은 진행중 제한 409 보다 앞선다")
	void badRequestComesBeforeTheLimit() throws Exception {
		Caller owner = newGuest();
		insertJourney(owner.userId(), null, LABEL_IN_PROGRESS);
		UUID planned = insertJourney(owner.userId(), null, LABEL_PLANNING);

		MvcResult badBody = patchStatus(owner.token(), planned.toString(), "{\"status\":\"DONE\"}");
		MvcResult badPath = patchStatusTo(owner.token(), "abc", "IN_PROGRESS");

		ApiJson.error(badBody, ErrorCode.INVALID_REQUEST);
		ApiJson.error(badPath, ErrorCode.INVALID_REQUEST);
		assertThat(statusLabelOf(planned)).isEqualTo(LABEL_PLANNING);
	}

	@Test
	@DisplayName("AC-MG-L9 404(없는 Journey)는 진행중 제한 409 보다 앞선다")
	void notFoundComesBeforeTheLimit() throws Exception {
		Caller owner = newGuest();
		insertJourney(owner.userId(), null, LABEL_IN_PROGRESS);

		MvcResult result = patchStatusTo(owner.token(), UUID.randomUUID().toString(), "IN_PROGRESS");

		ApiJson.error(result, ErrorCode.JOURNEY_NOT_FOUND);
	}

	@Test
	@DisplayName("AC-MG-L9 403(남의 Journey)은 요청자가 진행중을 갖고 있어도 403 이고, 남의 Journey 는 불변이다")
	void forbiddenComesBeforeTheLimitEvenWhenRequesterIsRunning() throws Exception {
		Caller requester = newGuest();
		Caller stranger = newGuest();
		insertJourney(requester.userId(), null, LABEL_IN_PROGRESS);
		UUID others = insertJourney(stranger.userId(), null, LABEL_PLANNING);
		StatusSnapshot before = snapshotOf(others);

		MvcResult result = start(requester, others);

		ApiJson.error(result, ErrorCode.FORBIDDEN);
		assertThat(snapshotOf(others)).isEqualTo(before);
	}

	@Test
	@DisplayName("AC-MG-L9 소유자가 NULL 인 Journey 는 요청자가 진행중을 갖고 있어도 403 이다")
	void ownerlessJourneyIsForbiddenEvenWhenRequesterIsRunning() throws Exception {
		Caller requester = newGuest();
		insertJourney(requester.userId(), null, LABEL_IN_PROGRESS);
		UUID ownerless = insertJourney(null, null, LABEL_PLANNING);

		MvcResult result = start(requester, ownerless);

		ApiJson.error(result, ErrorCode.FORBIDDEN);
		assertThat(statusLabelOf(ownerless)).isEqualTo(LABEL_PLANNING);
	}
}
