package com.npjourney.journey.service;

import com.npjourney.record.entity.EventLog;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/**
 * 추천 이유 생성 실패 1건을 event_log(reason_generation_failed) 1행으로 만든다.
 * payload 는 {journeyId, cause} 2키 JSON 이며 예외 메시지·사용자 식별 값은 넣지 않는다.
 */
public final class ReasonGenerationEvents {

    public static final String EVENT_TYPE = "reason_generation_failed";

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private ReasonGenerationEvents() {
    }

    public static EventLog failed(String userId, String sessionId, UUID journeyId, ReasonFailureCause cause) {
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("journeyId", journeyId.toString());
        payload.put("cause", cause.name());
        return EventLog.of(userId, sessionId, journeyId, EVENT_TYPE, JSON_MAPPER.writeValueAsString(payload));
    }
}
