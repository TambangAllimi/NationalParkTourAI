package com.npjourney.journey.integration;

import static com.npjourney.pipeline.orchestration.OrchestrationFixtures.timeline;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.journey.integration.JourneyPortStubs.ScriptableReasonGeneration;
import com.npjourney.journey.integration.JourneyPortStubs.ScriptableReasonGeneration.ReasonCall;
import com.npjourney.pipeline.dto.ReasonResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Step E 스텁(게이트)의 동작 계약을 고정한다. Spring 없음. 통합 테스트가 이 스텁의 "release 는 이후 호출도 통과시킨다",
 * "reset 은 대기자를 풀고 게이트를 다시 닫는다" 에 의존하므로(공유 컨텍스트에서 이전 테스트의 대기 작업이 다음 테스트를
 * 굶기지 않아야 한다) 별도로 검증한다.
 */
@DisplayName("ScriptableReasonGeneration (Step E 스텁의 게이트 계약)")
class ScriptableReasonGenerationTest {

	private static final Duration SHORT = Duration.ofMillis(150);

	private final ScriptableReasonGeneration stub = ScriptableReasonGeneration.standalone();
	private final ExecutorService callers = Executors.newVirtualThreadPerTaskExecutor();
	private final TimelineDto timeline = timeline();

	@AfterEach
	void tearDown() {
		stub.reset();
		callers.shutdownNow();
	}

	private CompletableFuture<List<ReasonResultDto>> callAsync() {
		return CompletableFuture.supplyAsync(() -> stub.generate(timeline, List.of()), callers);
	}

	@Test
	@DisplayName("기본은 게이트 닫힘: 진입은 기록되지만 release 전에는 돌아오지 않는다")
	void gateIsClosedByDefault() {
		CompletableFuture<List<ReasonResultDto>> call = callAsync();

		stub.awaitCalls(1);

		assertThat(stub.count()).isEqualTo(1);
		Eventually.holds("게이트가 닫혀 있는 동안 호출이 끝나지 않는다", () -> !call.isDone(), SHORT);
	}

	@Test
	@DisplayName("release 는 기다리던 호출을 풀고 기본 응답(슬롯마다 이유-{seqNo})을 돌려준다")
	void releaseFreesWaitersWithDefaultReasons() {
		CompletableFuture<List<ReasonResultDto>> call = callAsync();
		stub.awaitCalls(1);

		stub.release();

		List<ReasonResultDto> result = Eventually.await("release 후 호출 완료", () -> call.getNow(null),
				value -> value != null);
		assertThat(result).extracting(ReasonResultDto::seqNo).containsExactly(1, 2, 3);
		assertThat(result).extracting(ReasonResultDto::reason).containsExactly("이유-1", "이유-2", "이유-3");
	}

	@Test
	@DisplayName("release 이후의 호출도 즉시 통과한다(대기하지 않는다)")
	void releaseAlsoPassesLaterCalls() {
		stub.release();

		List<ReasonResultDto> result = stub.generate(timeline, List.of());

		assertThat(result).hasSize(3);
		assertThat(stub.count()).isEqualTo(1);
	}

	@Test
	@DisplayName("reset 은 대기자를 풀고 게이트를 다시 닫으며 기록을 지운다")
	void resetFreesWaitersReclosesGateAndClearsRecords() {
		CompletableFuture<List<ReasonResultDto>> stale = callAsync();
		stub.awaitCalls(1);

		stub.reset();

		assertThat(Eventually.await("reset 후 대기자 완료", () -> stale.getNow(null), value -> value != null)).hasSize(3);
		assertThat(stub.count()).isZero();
		CompletableFuture<List<ReasonResultDto>> next = callAsync();
		stub.awaitCalls(1);
		Eventually.holds("reset 후에는 게이트가 다시 닫혀 있다", () -> !next.isDone(), SHORT);
	}

	@Test
	@DisplayName("reset 은 열어 둔 게이트도 다시 닫고 응답 동작도 기본으로 되돌린다")
	void resetRearmsAnOpenedGateAndRestoresDefaultBehavior() {
		stub.respondWith(t -> List.of());
		stub.release();
		assertThat(stub.generate(timeline, List.of())).isEmpty();

		stub.reset();

		CompletableFuture<List<ReasonResultDto>> next = callAsync();
		stub.awaitCalls(1);
		Eventually.holds("게이트가 다시 닫혀 있다", () -> !next.isDone(), SHORT);
		stub.release();
		assertThat(Eventually.await("기본 응답", () -> next.getNow(null), value -> value != null)).hasSize(3);
	}

	@Test
	@DisplayName("respondWith 와 failWith 는 게이트를 연 뒤의 응답을 바꾼다")
	void respondWithAndFailWith() {
		stub.release();
		stub.respondWith(t -> List.of(new ReasonResultDto(2, "둘째만")));
		assertThat(stub.generate(timeline, List.of())).containsExactly(new ReasonResultDto(2, "둘째만"));

		stub.failWith(new IllegalArgumentException("실패 스크립트"));

		assertThatThrownBy(() -> stub.generate(timeline, List.of())).isInstanceOf(IllegalArgumentException.class)
				.hasMessage("실패 스크립트");
	}

	@Test
	@DisplayName("hang 은 게이트가 열려 있어도 인터럽트가 올 때까지 기다리고 인터럽트를 기록한다")
	void hangWaitsUntilInterrupted() throws Exception {
		stub.release();
		stub.hang();
		Thread[] holder = new Thread[1];
		CompletableFuture<Void> call = CompletableFuture.runAsync(() -> {
			holder[0] = Thread.currentThread();
			stub.generate(timeline, List.of());
		}, callers);
		stub.awaitCalls(1);
		Eventually.holds("hang 은 돌아오지 않는다", () -> !call.isDone(), SHORT);

		holder[0].interrupt();

		Eventually.await("인터럽트 기록", stub::interruptCount, count -> count == 1);
		assertThatThrownBy(call::get).hasCauseInstanceOf(IllegalStateException.class);
	}

	@Test
	@DisplayName("호출 기록: 타임라인·후보·트랜잭션 여부·스레드(가상 스레드 여부)")
	void recordsCallDetails() {
		stub.release();

		CompletableFuture.runAsync(() -> stub.generate(timeline, List.of()), callers).join();
		stub.generate(timeline, List.of());

		List<ReasonCall> calls = stub.calls();
		assertThat(calls).hasSize(2);
		assertThat(calls.get(0).timeline()).isSameAs(timeline);
		assertThat(calls.get(0).candidates()).isEmpty();
		assertThat(calls.get(0).transactionActive()).isFalse();
		assertThat(calls.get(0).virtualThread()).isTrue();
		assertThat(calls.get(1).virtualThread()).isFalse();
		assertThat(stub.activeConnectionsNow()).isEqualTo(JourneyPortStubs.NOT_MEASURABLE);
	}
}
