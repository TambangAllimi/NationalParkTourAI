package com.npjourney.pipeline.llm;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.annotation.Profile;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/**
 * 서버 기동 직후 모델을 미리 메모리에 올린다. 첫 Step A·E 호출이 모델 로딩(실측 15~25초)으로 읽기 타임아웃(15초)을
 * 넘겨 자연어 요청이 무시되던 문제를 막는다. Ollama 는 prompt 없는 /api/generate 를 "모델만 올리기"로 처리한다.
 * 기동을 막지 않도록 가상 스레드에서 1번만 보내고, 실패해도 경고만 남긴다(llm_call 이벤트는 남기지 않는다).
 */
@Slf4j
@Component
@Profile("!fake")
class LlmWarmup {

    /** 모델 로딩은 실측 최대 약 25초다. 넉넉히 기다리되 기동과는 무관한 백그라운드 호출이다. */
    static final Duration PRELOAD_TIMEOUT = Duration.ofMinutes(2);
    private static final String GENERATE_PATH = "/api/generate";
    private static final int HTTP_OK_MIN = 200;
    private static final int HTTP_OK_MAX = 299;

    private final LlmProperties properties;

    LlmWarmup(LlmProperties properties) {
        this.properties = properties;
    }

    @EventListener(ApplicationReadyEvent.class)
    void warmUpInBackground() {
        Thread.ofVirtual().name("llm-warmup").start(this::preload);
    }

    /** 모델을 올리면 true. 오류 응답·연결 실패·중단은 false(예외를 던지지 않는다). */
    boolean preload() {
        long startedAt = System.nanoTime();
        try {
            HttpResponse<Void> response = httpClient().send(preloadRequest(), HttpResponse.BodyHandlers.discarding());
            boolean loaded = response.statusCode() >= HTTP_OK_MIN && response.statusCode() <= HTTP_OK_MAX;
            logResult(loaded, "status=" + response.statusCode(), startedAt);
            return loaded;
        }
        catch (IOException | RuntimeException failure) {
            logResult(false, "exception=" + failure.getClass().getSimpleName(), startedAt);
            return false;
        }
        catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            logResult(false, "exception=InterruptedException", startedAt);
            return false;
        }
    }

    private HttpClient httpClient() {
        return HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(properties.connectTimeout())
                .build();
    }

    private HttpRequest preloadRequest() {
        String body = "{\"model\":\"" + properties.model() + "\",\"keep_alive\":\"" + properties.keepAlive() + "\"}";
        return HttpRequest.newBuilder(URI.create(properties.baseUrl() + GENERATE_PATH))
                .timeout(PRELOAD_TIMEOUT)
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(body))
                .build();
    }

    private void logResult(boolean loaded, String detail, long startedAt) {
        long elapsedMs = Duration.ofNanos(System.nanoTime() - startedAt).toMillis();
        if (loaded) {
            log.info("llm.warmup.done model={} elapsedMs={}", properties.model(), elapsedMs);
            return;
        }
        log.warn("llm.warmup.failed model={} {} elapsedMs={}", properties.model(), detail, elapsedMs);
    }
}
