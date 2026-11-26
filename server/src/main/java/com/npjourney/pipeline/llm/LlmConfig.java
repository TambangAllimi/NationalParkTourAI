package com.npjourney.pipeline.llm;

import com.npjourney.record.repository.EventLogRepository;
import java.net.http.HttpClient;
import java.time.Duration;
import org.springframework.ai.ollama.OllamaChatModel;
import org.springframework.ai.ollama.api.OllamaApi;
import org.springframework.ai.ollama.api.OllamaChatOptions;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Profile;
import org.springframework.core.retry.RetryPolicy;
import org.springframework.core.retry.RetryTemplate;
import org.springframework.http.client.JdkClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Ollama 호출 빈 조립. OllamaChatModel 빈은 반환 타입이 OllamaChatModel 이어야 자동 구성 빈이 물러난다.
 * 재시도 0회(Spring AI 기본 템플릿은 최대 10회·수 분 대기), 연결·읽기 타임아웃은 {@link LlmProperties}.
 * LlmClient 빈은 SpringAiLlmClient 를 EventLoggingLlmClient 로 감싼 1개뿐이다.
 * Step F 는 읽기 타임아웃만 다른 ChatModel(storyReadTimeout)을 쓰며, 이 모델은 빈이 아니다.
 */
@Configuration(proxyBeanMethods = false)
@Profile("!fake")
@EnableConfigurationProperties(LlmProperties.class)
public class LlmConfig {

    static final long NO_RETRY = 0;

    @Bean
    OllamaChatModel ollamaChatModel(LlmProperties properties) {
        return chatModel(properties, properties.readTimeout());
    }

    @Bean
    LlmClient llmClient(
            OllamaChatModel chatModel, LlmProperties properties, EventLogRepository eventLogRepository) {
        OllamaChatModel storyChatModel = chatModel(properties, properties.storyReadTimeout());
        return new EventLoggingLlmClient(
                new SpringAiLlmClient(chatModel, storyChatModel, properties), eventLogRepository, properties.model());
    }

    private static OllamaChatModel chatModel(LlmProperties properties, Duration readTimeout) {
        HttpClient httpClient = HttpClient.newBuilder()
                .version(HttpClient.Version.HTTP_1_1)
                .connectTimeout(properties.connectTimeout())
                .build();
        JdkClientHttpRequestFactory requestFactory = new JdkClientHttpRequestFactory(httpClient);
        requestFactory.setReadTimeout(readTimeout);
        OllamaApi ollamaApi = OllamaApi.builder()
                .baseUrl(properties.baseUrl())
                .restClientBuilder(RestClient.builder().requestFactory(requestFactory))
                .build();
        return OllamaChatModel.builder()
                .ollamaApi(ollamaApi)
                .options(OllamaChatOptions.builder().model(properties.model()).build())
                .retryTemplate(new RetryTemplate(RetryPolicy.withMaxRetries(NO_RETRY)))
                .build();
    }
}
