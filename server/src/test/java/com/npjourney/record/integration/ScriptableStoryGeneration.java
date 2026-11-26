package com.npjourney.record.integration;

import com.npjourney.record.dto.VisitLogDto;
import com.npjourney.record.service.StoryGeneration;
import java.time.Duration;
import java.util.List;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.springframework.transaction.support.TransactionSynchronizationManager;

/**
 * 통합 테스트용 Step F 스텁(Handoff 6.0). 받은 방문 기록과 진입 시점의 트랜잭션 여부를 기록하고, 문구 반환·예외·게이트 대기를
 * 테스트가 정한다. 상태는 {@link #reset()} 으로 초기화하며 reset 은 닫힌 게이트도 연다(남은 호출이 다음 테스트로 새지 않게).
 */
public final class ScriptableStoryGeneration implements StoryGeneration {

	public static final String DEFAULT_STORY = "스텁이 쓴 여행기 첫 문단이다.\n\n스텁이 쓴 둘째 문단이다.";

	/** 게이트가 열리지 않을 때 무한 대기를 막는 상한. */
	private static final Duration GATE_LIMIT = Duration.ofSeconds(30);

	/** generate 진입 시점의 기록. */
	public record Call(VisitLogDto visitLog, boolean transactionActive) {
	}

	private final List<Call> calls = new CopyOnWriteArrayList<>();
	private volatile String story = DEFAULT_STORY;
	private volatile RuntimeException failure;
	private volatile CountDownLatch gate;

	@Override
	public String generate(VisitLogDto visitLog) {
		calls.add(new Call(visitLog, TransactionSynchronizationManager.isActualTransactionActive()));
		CountDownLatch currentGate = gate;
		if (currentGate != null) {
			awaitQuietly(currentGate);
		}
		RuntimeException currentFailure = failure;
		if (currentFailure != null) {
			throw currentFailure;
		}
		return story;
	}

	private static void awaitQuietly(CountDownLatch latch) {
		try {
			if (!latch.await(GATE_LIMIT.toMillis(), TimeUnit.MILLISECONDS)) {
				throw new IllegalStateException("ScriptableStoryGeneration: 게이트가 열리지 않았다.");
			}
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new IllegalStateException("ScriptableStoryGeneration: 대기 중 인터럽트", e);
		}
	}

	/** 다음 호출부터 이 문구를 돌려준다. */
	public void respond(String value) {
		this.story = value;
	}

	/** 다음 호출부터 이 예외를 던진다. */
	public void fail(RuntimeException exception) {
		this.failure = exception;
	}

	/** 게이트를 닫는다: 이후 호출은 {@link #openGate()} 까지 기다린다. */
	public void closeGate() {
		this.gate = new CountDownLatch(1);
	}

	public void openGate() {
		CountDownLatch currentGate = gate;
		if (currentGate != null) {
			currentGate.countDown();
		}
	}

	/** 호출이 count 건 이상 들어올 때까지 기다린다. 시간 안에 오지 않으면 false. */
	public boolean awaitCalls(int count, Duration timeout) throws InterruptedException {
		long deadline = System.nanoTime() + timeout.toNanos();
		while (calls.size() < count) {
			if (System.nanoTime() > deadline) {
				return false;
			}
			Thread.sleep(20);
		}
		return true;
	}

	public List<Call> calls() {
		return List.copyOf(calls);
	}

	public int callCount() {
		return calls.size();
	}

	public void reset() {
		openGate();
		gate = null;
		failure = null;
		story = DEFAULT_STORY;
		calls.clear();
	}
}
