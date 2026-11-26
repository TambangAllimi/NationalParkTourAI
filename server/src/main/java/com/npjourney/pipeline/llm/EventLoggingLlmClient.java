package com.npjourney.pipeline.llm;

import com.npjourney.record.entity.EventLog;
import com.npjourney.record.repository.EventLogRepository;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import lombok.extern.slf4j.Slf4j;
import tools.jackson.databind.json.JsonMapper;

/**
 * LLM 호출 1회마다 event_log(llm_call) 1행을 남기는 데코레이터.
 * payload 는 {step, latencyMs, model, success} 4키이며 텍스트·응답·예외 메시지를 넣지 않는다.
 * 저장 실패는 WARN 만 남기고 원래 결과·예외를 바꾸지 않는다. 빈으로 등록하지 않는다 — {@link LlmConfig} 가 조립한다.
 */
@Slf4j
final class EventLoggingLlmClient implements LlmClient {

    static final String EVENT_TYPE = "llm_call";

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private final LlmClient delegate;
    private final EventLogRepository eventLogRepository;
    private final String model;

    EventLoggingLlmClient(LlmClient delegate, EventLogRepository eventLogRepository, String model) {
        this.delegate = delegate;
        this.eventLogRepository = eventLogRepository;
        this.model = model;
    }

    @Override
    public String complete(LlmStep step, String systemPrompt, String userPrompt) {
        long start = System.nanoTime();
        try {
            String text = delegate.complete(step, systemPrompt, userPrompt);
            record(step, start, true);
            return text;
        } catch (RuntimeException e) {
            record(step, start, false);
            throw e;
        }
    }

    /** 지표 기록 실패가 사용자 흐름을 막지 않게 저장 예외는 클래스 이름만 남기고 삼킨다. */
    private void record(LlmStep step, long startNanos, boolean success) {
        long latencyMs = Duration.ofNanos(System.nanoTime() - startNanos).toMillis();
        try {
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("step", step.eventValue());
            payload.put("latencyMs", latencyMs);
            payload.put("model", model);
            payload.put("success", success);
            eventLogRepository.save(
                    EventLog.of(null, null, null, EVENT_TYPE, JSON_MAPPER.writeValueAsString(payload)));
        } catch (RuntimeException e) {
            log.warn("llm.call.event.failed step={} exception={}", step.eventValue(), e.getClass().getSimpleName());
        }
    }
}
