package com.npjourney.pipeline.llm;

import com.npjourney.record.dto.VisitLogDto;
import com.npjourney.record.service.StoryGeneration;
import java.util.Objects;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/**
 * {@link StoryGeneration} 실구현: Step F(AI 여행기 생성). 방문 기록으로 만든 프롬프트({@link StoryPrompts})로 LLM 을
 * 1회 호출하고, 응답은 {@link StoryResponseParser} 가 검증한다. 거절이면 LLM_CALL_FAILED(502). 재시도·트랜잭션 없음.
 * 로그에는 장소 수·결과·규칙 이름·길이·시간만 남긴다(기록·프롬프트·응답 없음).
 */
@Service
@Profile("!fake")
public class StoryGenerationService implements StoryGeneration {

    private final LlmClient llmClient;

    public StoryGenerationService(LlmClient llmClient) {
        this.llmClient = Objects.requireNonNull(llmClient, "llmClient");
    }

    @Override
    public String generate(VisitLogDto visitLog) {
        throw new UnsupportedOperationException("S4");
    }
}
