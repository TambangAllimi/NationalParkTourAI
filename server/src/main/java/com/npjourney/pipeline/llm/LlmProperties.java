package com.npjourney.pipeline.llm;

import java.time.Duration;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.ConstructorBinding;

/**
 * Ollama 호출 설정(app.llm.*). yml 이 없어도 코드 기본값으로 동작하고, 잘못된 값이면 기동을 거부한다.
 * keepAlive 는 Ollama 형식("30m", "-1")을 검사하지 않는다(Ollama 가 판단).
 * storyReadTimeout 은 Step F(여행기 생성)에만 쓰는 읽기 타임아웃이다(Step A·E 는 readTimeout).
 */
@ConfigurationProperties("app.llm")
public record LlmProperties(
        String baseUrl,
        String model,
        Duration connectTimeout,
        Duration readTimeout,
        String keepAlive,
        Duration storyReadTimeout) {

    static final String DEFAULT_BASE_URL = "http://localhost:11434";
    static final String DEFAULT_MODEL = "exaone3.5:7.8b";
    static final Duration DEFAULT_CONNECT_TIMEOUT = Duration.ofSeconds(2);
    static final Duration DEFAULT_READ_TIMEOUT = Duration.ofSeconds(15);
    static final String DEFAULT_KEEP_ALIVE = "30m";
    static final Duration DEFAULT_STORY_READ_TIMEOUT = Duration.ofSeconds(50);

    /** 바인딩 대상. 보조 생성자가 있어 정규 생성자를 명시한다. */
    @ConstructorBinding
    public LlmProperties {
        baseUrl = textOrDefault(baseUrl, DEFAULT_BASE_URL, "app.llm.base-url");
        model = textOrDefault(model, DEFAULT_MODEL, "app.llm.model");
        connectTimeout = positiveOrDefault(connectTimeout, DEFAULT_CONNECT_TIMEOUT, "app.llm.connect-timeout");
        readTimeout = positiveOrDefault(readTimeout, DEFAULT_READ_TIMEOUT, "app.llm.read-timeout");
        keepAlive = textOrDefault(keepAlive, DEFAULT_KEEP_ALIVE, "app.llm.keep-alive");
        storyReadTimeout = positiveOrDefault(
                storyReadTimeout, DEFAULT_STORY_READ_TIMEOUT, "app.llm.story-read-timeout");
    }

    /** Step F 타임아웃을 기본값으로 두는 생성자(기존 5인자 호출 호환). */
    public LlmProperties(
            String baseUrl, String model, Duration connectTimeout, Duration readTimeout, String keepAlive) {
        this(baseUrl, model, connectTimeout, readTimeout, keepAlive, null);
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
