package com.npjourney.record.service;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.record.dto.TravelStoryResponseDto;
import com.npjourney.record.dto.VisitLogDto;
import java.util.UUID;
import java.util.concurrent.TimeUnit;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * STY-01 흐름: tx1(확인·방문 기록 조립) → 트랜잭션 밖 Step F 1회 → tx2(Journey 잠금 후 저장).
 * LLM 호출 동안 커넥션·잠금을 잡지 않도록 이 클래스에는 트랜잭션을 두지 않는다(SES-02 와 같은 분리).
 * 로그는 LLM 단계에 들어간 경우만 journeyId·결과·시간으로 1줄 남긴다(기록·본문·예외 메시지 없음).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class TravelStoryCreateService {

    private final TravelStoryService storyService;
    private final StoryGeneration storyGeneration;

    public TravelStoryResponseDto create(UUID journeyId) {
        long startNanos = System.nanoTime();
        VisitLogDto visitLog = storyService.prepareGeneration(journeyId);

        String content;
        try {
            content = storyGeneration.generate(visitLog);
        } catch (BusinessException e) {
            if (e.errorCode() == ErrorCode.LLM_CALL_FAILED) {
                logOutcome(journeyId, Outcome.LLM_FAILED, startNanos);
            }
            throw e;
        }

        try {
            TravelStoryResponseDto result = storyService.saveGenerated(journeyId, content);
            logOutcome(journeyId, Outcome.CREATED, startNanos);
            return result;
        } catch (BusinessException e) {
            if (e.errorCode() == ErrorCode.DUPLICATE_STORY) {
                logOutcome(journeyId, Outcome.DUPLICATE_AFTER_GENERATION, startNanos);
            } else if (e.errorCode() == ErrorCode.JOURNEY_NOT_FOUND) {
                logOutcome(journeyId, Outcome.JOURNEY_GONE, startNanos);
            }
            throw e;
        }
    }

    private static void logOutcome(UUID journeyId, Outcome outcome, long startNanos) {
        log.info("story.create journeyId={} outcome={} elapsedMs={}", journeyId, outcome.name(),
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startNanos));
    }

    /** LLM 단계에 들어간 뒤의 결과. */
    private enum Outcome {
        CREATED, LLM_FAILED, DUPLICATE_AFTER_GENERATION, JOURNEY_GONE
    }
}
