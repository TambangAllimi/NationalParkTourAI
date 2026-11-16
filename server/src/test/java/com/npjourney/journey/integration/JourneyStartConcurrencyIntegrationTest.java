package com.npjourney.journey.integration;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.service.JourneyService;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * 상태 전이 동시성(AC-MG-L4·L5·L6·E10). 경쟁 테스트(L4)는 2스레드를 동시에 쏘고, 결정론 테스트(L5·L6·E10)는 별도
 * 커넥션이 사용자 행을 FOR UPDATE 로 쥐고 있는 동안 요청이 "블록된다"는 것과 풀린 뒤의 결과를 확인한다. 잠금이 없거나
 * 확인이 잠금 앞에 있으면 L5 는 블록 단언에서, L4 는 두 건 200 으로 실패한다.
 */
@DisplayName("상태 전이 동시성 (통합: 사용자 행 비관적 잠금, 2스레드 경쟁 20라운드 + 잠금 대기 결정론)")
class JourneyStartConcurrencyIntegrationTest extends ManageIntegrationSupport {

	private static final int RACE_ROUNDS = 20;
	private static final String ANOTHER_IN_PROGRESS = JourneyService.ANOTHER_IN_PROGRESS_MESSAGE;
	private static final String DEFAULT_MESSAGE = ErrorCode.INVALID_STATUS_TRANSITION.defaultMessage();

	private record Responses(List<MvcResult> results) {

		List<Integer> statuses() {
			return results.stream().map(ManageIntegrationSupport::httpStatusOf).sorted().toList();
		}

		MvcResult withStatus(int status) {
			return results.stream().filter(result -> httpStatusOf(result) == status).findFirst().orElseThrow();
		}
	}

	/** 두 요청을 래치로 맞춰 동시에 시작한다. */
	private static Responses fireTogether(Callable<MvcResult> first, Callable<MvcResult> second) throws Exception {
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try {
			CountDownLatch ready = new CountDownLatch(2);
			CountDownLatch go = new CountDownLatch(1);
			Future<MvcResult> a = pool.submit(waitingThen(ready, go, first));
			Future<MvcResult> b = pool.submit(waitingThen(ready, go, second));
			assertThat(ready.await(10, TimeUnit.SECONDS)).as("두 스레드가 출발선에 모였다").isTrue();
			go.countDown();
			return new Responses(List.of(resultOf(a), resultOf(b)));
		}
		finally {
			pool.shutdownNow();
		}
	}

	private static Callable<MvcResult> waitingThen(CountDownLatch ready, CountDownLatch go, Callable<MvcResult> call) {
		return () -> {
			ready.countDown();
			go.await();
			return call.call();
		};
	}

	// ---- L4 ----

	@Test
	@DisplayName("AC-MG-L4 같은 사용자의 계획중 Journey 2개를 동시에 시작하면 정확히 한 건 200·한 건 409(신규 메시지)이고 진행중은 1개다 (20라운드, 매 라운드 새 사용자)")
	void exactlyOneOfTwoConcurrentStartsWins() throws Exception {
		for (int round = 1; round <= RACE_ROUNDS; round++) {
			Caller owner = newGuest();
			UUID x = insertJourney(owner.userId(), null, LABEL_PLANNING);
			UUID y = insertJourney(owner.userId(), null, LABEL_PLANNING);

			Responses responses = fireTogether(() -> patchStatusTo(owner.token(), x.toString(), "IN_PROGRESS"),
					() -> patchStatusTo(owner.token(), y.toString(), "IN_PROGRESS"));

			String at = "라운드 " + round;
			assertThat(responses.statuses()).as(at + " 상태코드").containsExactly(200, 409);
			JsonNode error = ApiJson.error(responses.withStatus(409), ErrorCode.INVALID_STATUS_TRANSITION);
			assertThat(error.get("message").stringValue()).as(at + " 409 메시지").isEqualTo(ANOTHER_IN_PROGRESS);
			assertThat(countJourneysWithStatus(owner.userId(), LABEL_IN_PROGRESS)).as(at + " 진행중 개수").isEqualTo(1);
			assertThat(countJourneysWithStatus(owner.userId(), LABEL_PLANNING)).as(at + " 계획중 개수").isEqualTo(1);
		}
	}

	// ---- L5 ----

	@Test
	@DisplayName("AC-MG-L5 사용자 행이 FOR UPDATE 로 잠긴 동안 시작 요청은 블록되고, 그 사이 다른 Journey 가 진행중으로 커밋되면 풀린 요청은 409(신규 메시지)를 받는다 — 잠금 획득 뒤에 확인한다")
	void startBlocksOnTheUserRowAndChecksAfterAcquiringTheLock() throws Exception {
		Caller owner = newGuest();
		UUID x = insertJourney(owner.userId(), null, LABEL_PLANNING);
		UUID y = insertJourney(owner.userId(), null, LABEL_PLANNING);
		ExecutorService pool = Executors.newSingleThreadExecutor();
		try (UserRowLock lock = lockUserRow(owner.userId())) {
			Future<MvcResult> start = pool.submit(() -> patchStatusTo(owner.token(), y.toString(), "IN_PROGRESS"));

			assertBlocked(start, "Y 시작 요청");
			lock.execute("update journey set status = ? where journey_id = cast(? as uuid)", LABEL_IN_PROGRESS,
					x.toString());
			lock.commit();

			MvcResult result = resultOf(start);
			JsonNode error = ApiJson.error(result, ErrorCode.INVALID_STATUS_TRANSITION);
			assertThat(error.get("message").stringValue()).isEqualTo(ANOTHER_IN_PROGRESS);
			assertThat(statusLabelOf(y)).isEqualTo(LABEL_PLANNING);
			assertThat(statusLabelOf(x)).isEqualTo(LABEL_IN_PROGRESS);
		}
		finally {
			pool.shutdownNow();
		}
	}

	@Test
	@DisplayName("AC-MG-L5 잠금을 쥔 쪽이 아무것도 바꾸지 않고 풀면 블록돼 있던 시작 요청은 200 으로 끝난다")
	void blockedStartProceedsWhenTheLockIsReleased() throws Exception {
		Caller owner = newGuest();
		UUID y = insertJourney(owner.userId(), null, LABEL_PLANNING);
		ExecutorService pool = Executors.newSingleThreadExecutor();
		try (UserRowLock lock = lockUserRow(owner.userId())) {
			Future<MvcResult> start = pool.submit(() -> patchStatusTo(owner.token(), y.toString(), "IN_PROGRESS"));

			assertBlocked(start, "Y 시작 요청");
			lock.commit();

			ApiJson.successData(resultOf(start), 200);
			assertThat(statusLabelOf(y)).isEqualTo(LABEL_IN_PROGRESS);
		}
		finally {
			pool.shutdownNow();
		}
	}

	// ---- L6 ----

	@Test
	@DisplayName("AC-MG-L6 같은 Journey 를 동시에 시작 2건: 사용자 행 잠금으로 둘 다 블록됐다가 풀리면 한 건 200·한 건 409(기본 메시지)이고 Journey 는 진행중이다")
	void sameJourneyStartedTwiceGivesOneSuccessAndOneDefaultConflict() throws Exception {
		Caller owner = newGuest();
		UUID target = insertJourney(owner.userId(), null, LABEL_PLANNING);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try (UserRowLock lock = lockUserRow(owner.userId())) {
			Future<MvcResult> first = pool.submit(() -> patchStatusTo(owner.token(), target.toString(), "IN_PROGRESS"));
			Future<MvcResult> second = pool.submit(() -> patchStatusTo(owner.token(), target.toString(), "IN_PROGRESS"));

			assertBlocked(first, "첫 번째 시작 요청");
			assertBlocked(second, "두 번째 시작 요청");
			lock.commit();

			Responses responses = new Responses(List.of(resultOf(first), resultOf(second)));
			assertThat(responses.statuses()).containsExactly(200, 409);
			JsonNode error = ApiJson.error(responses.withStatus(409), ErrorCode.INVALID_STATUS_TRANSITION);
			assertThat(error.get("message").stringValue()).as("신규 메시지가 아니라 기본 메시지").isEqualTo(DEFAULT_MESSAGE);
			assertThat(statusLabelOf(target)).isEqualTo(LABEL_IN_PROGRESS);
		}
		finally {
			pool.shutdownNow();
		}
	}

	@Test
	@DisplayName("AC-MG-L6 같은 Journey 를 래치로 맞춰 동시에 시작해도(20라운드) 한 건 200·한 건 409(기본 메시지)이고 진행중은 1개다")
	void sameJourneyRaceHasExactlyOneWinner() throws Exception {
		for (int round = 1; round <= RACE_ROUNDS; round++) {
			Caller owner = newGuest();
			UUID target = insertJourney(owner.userId(), null, LABEL_PLANNING);

			Responses responses = fireTogether(() -> patchStatusTo(owner.token(), target.toString(), "IN_PROGRESS"),
					() -> patchStatusTo(owner.token(), target.toString(), "IN_PROGRESS"));

			String at = "라운드 " + round;
			assertThat(responses.statuses()).as(at).containsExactly(200, 409);
			JsonNode error = ApiJson.error(responses.withStatus(409), ErrorCode.INVALID_STATUS_TRANSITION);
			assertThat(error.get("message").stringValue()).as(at).isEqualTo(DEFAULT_MESSAGE);
			assertThat(statusLabelOf(target)).as(at).isEqualTo(LABEL_IN_PROGRESS);
		}
	}

	// ---- E10 ----

	@Test
	@DisplayName("AC-MG-E10 같은 진행중 Journey 에 COMPLETED 를 동시에 2건: 둘 다 블록됐다가 풀리면 한 건 200·한 건 409 이고 journey_completed 행은 정확히 1개다")
	void doubleCompleteWritesExactlyOneEvent() throws Exception {
		Caller owner = newGuest();
		String sessionId = insertSessionRow(owner.userId(), SessionRow.full());
		UUID target = insertJourney(owner.userId(), sessionId, LABEL_IN_PROGRESS, 4, 2);
		ExecutorService pool = Executors.newFixedThreadPool(2);
		try (UserRowLock lock = lockUserRow(owner.userId())) {
			List<Future<MvcResult>> requests = new ArrayList<>();
			for (int i = 0; i < 2; i++) {
				requests.add(pool.submit(() -> patchStatusTo(owner.token(), target.toString(), "COMPLETED")));
			}

			assertBlocked(requests.get(0), "첫 번째 종료 요청");
			assertBlocked(requests.get(1), "두 번째 종료 요청");
			lock.commit();

			Responses responses = new Responses(List.of(resultOf(requests.get(0)), resultOf(requests.get(1))));
			assertThat(responses.statuses()).containsExactly(200, 409);
			ApiJson.error(responses.withStatus(409), ErrorCode.INVALID_STATUS_TRANSITION);
			assertThat(statusLabelOf(target)).isEqualTo(LABEL_COMPLETED);
			assertThat(completedEventCount(target)).as("journey_completed 행").isEqualTo(1);
		}
		finally {
			pool.shutdownNow();
		}
	}

	@Test
	@DisplayName("AC-MG-E10 같은 진행중 Journey 를 래치로 맞춰 동시에 종료해도(20라운드) 한 건 200·한 건 409 이고 journey_completed 행은 1개다")
	void doubleCompleteRaceWritesExactlyOneEvent() throws Exception {
		for (int round = 1; round <= RACE_ROUNDS; round++) {
			Caller owner = newGuest();
			UUID target = insertJourney(owner.userId(), null, LABEL_IN_PROGRESS);

			Responses responses = fireTogether(() -> patchStatusTo(owner.token(), target.toString(), "COMPLETED"),
					() -> patchStatusTo(owner.token(), target.toString(), "COMPLETED"));

			String at = "라운드 " + round;
			assertThat(responses.statuses()).as(at).containsExactly(200, 409);
			assertThat(completedEventCount(target)).as(at + " journey_completed 행").isEqualTo(1);
		}
	}
}
