package com.npjourney.common.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

/**
 * 비동기 실행 설정. Step E(추천 이유 생성) 전용 실행기는 풀 크기와 유한 큐를 프로퍼티로 조정한다.
 * 큐가 가득 차면 기본 AbortPolicy 로 거절되어 호출자가 FAILED 로 기록한다.
 * 이름 없는 {@code @Async} 는 무제한 스레드 실행기로 떨어지므로 항상 실행기 이름을 명시한다.
 */
@Configuration
@EnableAsync
public class AsyncConfig {

    public static final String STEP_E_EXECUTOR = "stepEExecutor";

    private static final String STEP_E_THREAD_NAME_PREFIX = "step-e-";

    @Bean(name = STEP_E_EXECUTOR)
    ThreadPoolTaskExecutor stepEExecutor(
            @Value("${app.journey.reason-pool-size:2}") int poolSize,
            @Value("${app.journey.reason-queue-capacity:50}") int queueCapacity) {
        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(poolSize);
        executor.setMaxPoolSize(poolSize);
        executor.setQueueCapacity(queueCapacity);
        executor.setThreadNamePrefix(STEP_E_THREAD_NAME_PREFIX);
        return executor;
    }
}
