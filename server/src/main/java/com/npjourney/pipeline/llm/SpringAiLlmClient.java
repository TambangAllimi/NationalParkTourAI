package com.npjourney.pipeline.llm;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import java.time.Duration;
import java.util.List;
import lombok.extern.slf4j.Slf4j;
import org.springframework.ai.chat.messages.SystemMessage;
import org.springframework.ai.chat.messages.UserMessage;
import org.springframework.ai.chat.model.ChatModel;
import org.springframework.ai.chat.model.ChatResponse;
import org.springframework.ai.chat.model.Generation;
import org.springframework.ai.chat.prompt.Prompt;
import org.springframework.ai.ollama.api.OllamaChatOptions;

/**
 * Spring AI ChatModel(Ollama) 어댑터. JSON 모드·temperature 0·출력 토큰 상한으로 1회 호출하고,
 * 실패·빈 응답을 {@code BusinessException(ErrorCode.LLM_CALL_FAILED)} 로 바꾼다(원인 메시지 미전달).
 * Step F({@link LlmStep#STORY_GENERATION})는 읽기 타임아웃이 다른 storyChatModel 로 보내고 옵션은 같다.
 * 빈으로 등록하지 않는다 — {@link LlmConfig} 가 조립한다.
 */
@Slf4j
final class SpringAiLlmClient implements LlmClient {

    static final double TEMPERATURE = 0.0;
    static final String JSON_FORMAT = "json";

    private final ChatModel chatModel;
    private final ChatModel storyChatModel;
    private final LlmProperties properties;

    SpringAiLlmClient(ChatModel chatModel, LlmProperties properties) {
        this(chatModel, chatModel, properties);
    }

    SpringAiLlmClient(ChatModel chatModel, ChatModel storyChatModel, LlmProperties properties) {
        this.chatModel = chatModel;
        this.storyChatModel = storyChatModel;
        this.properties = properties;
    }

    @Override
    public String complete(LlmStep step, String systemPrompt, String userPrompt) {
        Prompt prompt = new Prompt(
                List.of(new SystemMessage(systemPrompt), new UserMessage(userPrompt)), optionsFor(step));
        long start = System.nanoTime();
        ChatModel model = step == LlmStep.STORY_GENERATION ? storyChatModel : chatModel;
        ChatResponse response;
        try {
            response = model.call(prompt);
        } catch (RuntimeException e) {
            // 메시지·스택 트레이스에 프롬프트·응답 본문이 섞일 수 있어 클래스 이름만 남긴다.
            log.warn("llm.call.failed step={} elapsedMs={} exception={}",
                    step.eventValue(), Duration.ofNanos(System.nanoTime() - start).toMillis(),
                    e.getClass().getSimpleName());
            throw new BusinessException(ErrorCode.LLM_CALL_FAILED);
        }
        return nonBlankText(response);
    }

    private OllamaChatOptions optionsFor(LlmStep step) {
        return OllamaChatOptions.builder()
                .model(properties.model())
                .temperature(TEMPERATURE)
                .format(JSON_FORMAT)
                .keepAlive(properties.keepAlive())
                .numPredict(step.maxOutputTokens())
                .build();
    }

    /** 응답·결과·출력·텍스트 중 하나라도 비면 실패다(계약: null·빈 문자열 반환 금지). */
    private static String nonBlankText(ChatResponse response) {
        Generation result = response == null ? null : response.getResult();
        String text = result == null || result.getOutput() == null ? null : result.getOutput().getText();
        if (text == null || text.isBlank()) {
            throw new BusinessException(ErrorCode.LLM_CALL_FAILED);
        }
        return text;
    }
}
