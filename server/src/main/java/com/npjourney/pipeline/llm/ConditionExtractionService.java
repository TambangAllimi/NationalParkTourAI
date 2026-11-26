package com.npjourney.pipeline.llm;

import com.npjourney.common.enums.ReplanReason;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.pipeline.port.ConditionExtraction;
import java.time.Duration;
import java.util.Arrays;
import java.util.List;
import java.util.Objects;
import java.util.Set;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/**
 * {@link ConditionExtraction} 실구현: Step A(조건 추출)·Step A-prime(재계획 사유 해석)을 LLM 1회 호출로 처리한다.
 * 사용자 텍스트는 user 메시지에만 넣고, 응답은 {@link ExtractionResponseParser} 가 허용값으로 거른다.
 * 트랜잭션을 열지 않는다(외부 호출 중 커넥션을 잡지 않음). 로그에는 개수·시간만 남긴다(원문·추출 값 없음).
 */
@Slf4j
@Service
@Profile("!fake")
public class ConditionExtractionService implements ConditionExtraction {

    static final int MAX_INPUT_CODE_POINTS = 500;

    private final LlmClient llmClient;

    public ConditionExtractionService(LlmClient llmClient) {
        this.llmClient = llmClient;
    }

    @Override
    public ExtractedConditionDto extract(String userText, ExtractedConditionDto alreadyInput) {
        Objects.requireNonNull(userText, "userText");
        String text = limitCodePoints(userText.strip());
        if (text.isEmpty()) {
            log.debug("condition.extract skipped reason=blank");
            return ExtractedConditionDto.empty();
        }
        Set<ConditionField> requested = ConditionField.requestedFor(alreadyInput);
        if (requested.isEmpty()) {
            log.debug("condition.extract skipped reason=allFilled");
            return ExtractedConditionDto.empty();
        }
        long start = System.nanoTime();
        String body = llmClient.complete(
                LlmStep.CONDITION_EXTRACTION, ExtractionPrompts.conditionSystemPrompt(requested), text);
        ExtractedConditionDto result = ExtractionResponseParser.parseCondition(body, requested);
        log.info("condition.extract requested={} extracted={} elapsedMs={}",
                requested.size(), filledCount(result), elapsedMillis(start));
        return result;
    }

    @Override
    public List<ReplanReason> interpretReplan(String reasonText) {
        Objects.requireNonNull(reasonText, "reasonText");
        String text = limitCodePoints(reasonText.strip());
        if (text.isEmpty()) {
            return List.of();
        }
        long start = System.nanoTime();
        String body = llmClient.complete(LlmStep.REPLAN_INTERPRETATION, ExtractionPrompts.REPLAN_SYSTEM_PROMPT, text);
        List<ReplanReason> reasons = ExtractionResponseParser.parseReplan(body);
        log.info("replan.interpret codes={} elapsedMs={}", reasons.size(), elapsedMillis(start));
        return reasons;
    }

    /** 앞 MAX_INPUT_CODE_POINTS 코드 포인트만 남긴다(서로게이트 쌍을 자르지 않음). */
    private static String limitCodePoints(String text) {
        if (text.codePointCount(0, text.length()) <= MAX_INPUT_CODE_POINTS) {
            return text;
        }
        return text.substring(0, text.offsetByCodePoints(0, MAX_INPUT_CODE_POINTS));
    }

    private static long filledCount(ExtractedConditionDto result) {
        return Arrays.stream(ConditionField.values()).filter(field -> field.isFilledIn(result)).count();
    }

    private static long elapsedMillis(long startNanos) {
        return Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
    }
}
