package com.npjourney.common.config;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.core.task.TaskRejectedException;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * AsyncConfig(AC-JR-D9). common/config 는 JaCoCo 제외 대상이라 이 테스트가 설정 값을 직접 보호한다.
 * ApplicationContextRunner 로 AsyncConfig 만 올려 빈 정의와 프로퍼티 반영을 확인한다.
 */
@DisplayName("AsyncConfig (ApplicationContextRunner)")
class AsyncConfigTest {

	private static final long WAIT_SECONDS = 10;

	private final ApplicationContextRunner runner = new ApplicationContextRunner().withUserConfiguration(AsyncConfig.class);

	/** 빈 풀의 대기열 남은 용량. 비어 있는 상태에서는 설정한 queueCapacity 와 같다(0 이면 SynchronousQueue). */
	private static int queueCapacityOf(ThreadPoolTaskExecutor executor) {
		return executor.getThreadPoolExecutor().getQueue().remainingCapacity();
	}

	@Test
	@DisplayName("AC-JR-D9 실행기 이름 상수는 stepEExecutor 이고 @EnableAsync 가 켜져 있다")
	void exposesExecutorNameAndEnablesAsync() {
		assertThat(AsyncConfig.STEP_E_EXECUTOR).isEqualTo("stepEExecutor");
		assertThat(AsyncConfig.class.isAnnotationPresent(EnableAsync.class)).isTrue();
	}

	@Test
	@DisplayName("AC-JR-D9 기본값: stepEExecutor 는 ThreadPoolTaskExecutor, corePoolSize=maxPoolSize=2, 큐 50, 스레드 접두 step-e-")
	void defaultsAreTwoThreadsAndFiftyQueue() {
		runner.run(context -> {
			assertThat(context).hasNotFailed();
			ThreadPoolTaskExecutor executor = context.getBean(AsyncConfig.STEP_E_EXECUTOR, ThreadPoolTaskExecutor.class);

			assertThat(executor.getCorePoolSize()).isEqualTo(2);
			assertThat(executor.getMaxPoolSize()).isEqualTo(2);
			assertThat(queueCapacityOf(executor)).isEqualTo(50);
			assertThat(executor.getThreadNamePrefix()).isEqualTo("step-e-");
		});
	}

	@Test
	@DisplayName("AC-JR-D9 제출한 작업은 step-e- 접두 스레드에서 실행된다")
	void tasksRunOnPrefixedThreads() {
		runner.run(context -> {
			ThreadPoolTaskExecutor executor = context.getBean(AsyncConfig.STEP_E_EXECUTOR, ThreadPoolTaskExecutor.class);

			String threadName = executor.submit(() -> Thread.currentThread().getName()).get(WAIT_SECONDS,
					TimeUnit.SECONDS);

			assertThat(threadName).startsWith("step-e-");
		});
	}

	@Test
	@DisplayName("AC-JR-D9 프로퍼티 app.journey.reason-pool-size=1, reason-queue-capacity=0 이 풀·큐에 반영된다")
	void propertiesOverrideDefaults() {
		runner.withPropertyValues("app.journey.reason-pool-size=1", "app.journey.reason-queue-capacity=0")
				.run(context -> {
					assertThat(context).hasNotFailed();
					ThreadPoolTaskExecutor executor = context.getBean(AsyncConfig.STEP_E_EXECUTOR,
							ThreadPoolTaskExecutor.class);

					assertThat(executor.getCorePoolSize()).isEqualTo(1);
					assertThat(executor.getMaxPoolSize()).isEqualTo(1);
					assertThat(queueCapacityOf(executor)).isZero();
				});
	}

	@Test
	@DisplayName("AC-JR-D9 풀 1·큐 0 이면 점유 중 두 번째 제출은 TaskRejectedException 으로 거절된다(AbortPolicy)")
	void rejectsWhenSaturated() {
		runner.withPropertyValues("app.journey.reason-pool-size=1", "app.journey.reason-queue-capacity=0")
				.run(context -> {
					ThreadPoolTaskExecutor executor = context.getBean(AsyncConfig.STEP_E_EXECUTOR,
							ThreadPoolTaskExecutor.class);
					CountDownLatch started = new CountDownLatch(1);
					CountDownLatch release = new CountDownLatch(1);
					executor.execute(() -> {
						started.countDown();
						try {
							release.await();
						}
						catch (InterruptedException e) {
							Thread.currentThread().interrupt();
						}
					});
					try {
						assertThat(started.await(WAIT_SECONDS, TimeUnit.SECONDS)).isTrue();

						assertThatThrownBy(() -> executor.execute(() -> { }))
								.isInstanceOf(TaskRejectedException.class);
					}
					finally {
						release.countDown();
					}
				});
	}
}
