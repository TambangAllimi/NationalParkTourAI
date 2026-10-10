package com.npjourney.journey.integration;

import java.time.Duration;
import java.util.function.BooleanSupplier;
import java.util.function.Predicate;
import java.util.function.Supplier;

/**
 * 비동기 결과를 기다리는 폴링 도우미(JDK 만 사용, Awaitility 없음). 25ms 간격으로 확인하고 기본 한도는 10초다.
 * 한도를 넘으면 {@code what} 과 마지막으로 본 값을 담은 {@link AssertionError} 를 던진다.
 *
 * <p>부정·횟수 단언("커밋 전에는 실행되지 않음", "정확히 1회")은 이 도우미가 아니라 동기 경계(mock 호출)로 증명한다.
 */
public final class Eventually {

	public static final Duration DEFAULT_LIMIT = Duration.ofSeconds(10);
	public static final Duration POLL_INTERVAL = Duration.ofMillis(25);
	public static final Duration DEFAULT_HOLD = Duration.ofMillis(300);

	private Eventually() {
	}

	public static <T> T await(String what, Supplier<T> probe, Predicate<? super T> done) {
		return await(what, probe, done, DEFAULT_LIMIT);
	}

	/** probe 가 예외를 던지면 "아직 아님"으로 보고 계속 기다린다(마지막 예외는 실패 메시지에 남는다). */
	public static <T> T await(String what, Supplier<T> probe, Predicate<? super T> done, Duration limit) {
		long deadline = System.nanoTime() + limit.toNanos();
		Object last = null;
		while (true) {
			try {
				T value = probe.get();
				last = value;
				if (done.test(value)) {
					return value;
				}
			}
			catch (RuntimeException e) {
				last = e;
			}
			if (System.nanoTime() >= deadline) {
				throw new AssertionError("%s: %d ms 안에 조건이 만족되지 않았다. 마지막 값=%s".formatted(what, limit.toMillis(), last));
			}
			sleep(POLL_INTERVAL);
		}
	}

	/** {@code d} 동안 계속 참이어야 한다(부정 단언용, 가능하면 쓰지 말고 동기 경계로 증명한다). */
	public static void holds(String what, BooleanSupplier condition, Duration d) {
		long deadline = System.nanoTime() + d.toNanos();
		while (true) {
			if (!condition.getAsBoolean()) {
				throw new AssertionError("%s: 유지되어야 하는 조건이 깨졌다.".formatted(what));
			}
			if (System.nanoTime() >= deadline) {
				return;
			}
			sleep(POLL_INTERVAL);
		}
	}

	private static void sleep(Duration duration) {
		try {
			Thread.sleep(duration.toMillis());
		}
		catch (InterruptedException e) {
			Thread.currentThread().interrupt();
			throw new AssertionError("대기 중 인터럽트되었다.", e);
		}
	}
}
