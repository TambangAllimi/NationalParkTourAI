package com.npjourney.pipeline.llm;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Ollama 호출 설정(app.llm.*). yml 이 없어도 코드 기본값으로 동작하고, 잘못된 값이면 기동을 거부한다.
 * keepAlive 는 Ollama 형식("30m", "-1")을 검사하지 않는다(Ollama 가 판단).
 */
@ConfigurationProperties("app.llm")
public record LlmProperties(
        String baseUrl,
        String model,
        Duration connectTimeout,
        Duration readTimeout,
        String keepAlive) {

    static final String DEFAULT_BASE_URL = "http://localhost:11434";
    static final String DEFAULT_MODEL = "exaone3.5:7.8b";
    static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(2);
    static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(15);
    static final String DEFAULT_KEEP_ALIVE = "30m";

    public LlmProperties {
        baseUrl = textOrDefault(baseUrl, DEFAULT_BASE_URL, "app.llm.base-url");
        model = textOrDefault(model, DEFAULT_MODEL, "app.llm.model");
        connectTimeout = positiveOrDefault(connectTimeout, DEFAULT_CONNECT_TIMEOUT, "app.llm.connect-timeout");
        readTimeout = positiveOrDefault(readTimeout, DEFAULT_READ_TIMEOUT, "app.llm.read-timeout");
        keepAlive = textOrDefault(keepAlive, DEFAULT_KEEP_ALIVE, "app.llm.keep-alive");
    }

    /** 설정이 없을 때와 같은 코드 기본값 인스턴스. */
    public static LlmProperties defaults() {
        return new LlmProperties(null, null, null, null, null);
    }

    private static String textOrDefault(String value, String defaultValue, String key) {
        if (value == null) {
            return defaultValue;
        }
        if (value.isBlank()) {
            throw new IllegalArgumentException(key + " 는 비어 있을 수 없습니다.");
        }
        return value;
    }

    private static Duration positiveOrDefault(Duration value, Duration defaultValue, String key) {
        if (value == null) {
            return defaultValue;
        }
        if (value.isZero() || value.isNegative()) {
            throw new IllegalArgumentException(key + " 는 0보다 커야 합니다(현재 " + value + ").");
        }
        return value;
    }
}
