package com.npjourney.pipeline.llm;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.llm.StoryResponseParser.ParsedStory;
import com.npjourney.record.dto.VisitLogDto;
import com.npjourney.record.service.StoryGeneration;
import java.util.Objects;
import java.util.concurrent.TimeUnit;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/**
 * {@link StoryGeneration} 실구현: Step F(AI 여행기 생성). 방문 기록으로 만든 프롬프트({@link StoryPrompts})로 LLM 을
 * 1회 호출하고, 응답은 {@link StoryResponseParser} 가 검증한다. 거절이면 LLM_CALL_FAILED(502). 재시도·트랜잭션 없음.
 * 로그에는 장소 수·결과·규칙 이름·길이·시간만 남긴다(기록·프롬프트·응답 없음).
 */
@Slf4j
@Service
@Profile("!fake")
public class StoryGenerationService implements StoryGeneration {

    private static final String NO_RULE = "-";

    private final LlmClient llmClient;

    public StoryGenerationService(LlmClient llmClient) {
        this.llmClient = Objects.requireNonNull(llmClient, "llmClient");
    }

    @Override
    public String generate(VisitLogDto visitLog) {
        Objects.requireNonNull(visitLog, "visitLog");
        if (visitLog.isEmpty()) {
            throw new IllegalArgumentException("visitLog 가 비어 있습니다.");
        }
        long startNanos = System.nanoTime();
        int places = visitLog.items().size();
        String body;
        try {
            body = llmClient.complete(LlmStep.STORY_GENERATION, StoryPrompts.SYSTEM_PROMPT,
                    StoryPrompts.userPrompt(visitLog));
        } catch (RuntimeException e) {
            // 같은 인스턴스를 그대로 전파한다. 예외 메시지·스택은 로그에 넣지 않는다(기록이 섞일 수 있음).
            logOutcome(places, Outcome.CALL_FAILED, NO_RULE, 0, startNanos);
            throw e;
        }
        ParsedStory parsed = StoryResponseParser.parse(body);
        if (!parsed.accepted()) {
            logOutcome(places, Outcome.REJECTED, parsed.rejectRule().name(), 0, startNanos);
            throw new BusinessException(ErrorCode.LLM_CALL_FAILED);
        }
        String story = StoryPrompts.removeInputMarks(parsed.story());
        logOutcome(places, Outcome.OK, NO_RULE, story.codePointCount(0, story.length()), startNanos);
        return story;
    }

    private static void logOutcome(int places, Outcome outcome, String rule, int chars, long startNanos) {
        log.info("story.generate places={} outcome={} rule={} chars={} elapsedMs={}", places, outcome.name(), rule,
                chars, TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos));
    }

    /** Step F 1회 호출의 결과. */
    private enum Outcome {
        OK, REJECTED, CALL_FAILED
    }
}
