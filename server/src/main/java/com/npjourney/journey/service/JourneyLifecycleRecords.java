package com.npjourney.journey.service;

import com.npjourney.record.entity.EventLog;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;
import tools.jackson.databind.json.JsonMapper;

/** 상태 전이(생명주기) 이벤트의 event_log 행을 만든다. 사용자 식별 값·세션 id·장소명은 payload 에 넣지 않는다. */
final class JourneyLifecycleRecords {

    static final String JOURNEY_COMPLETED_EVENT_TYPE = "journey_completed";

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private JourneyLifecycleRecords() {
    }

    /** 종료 이벤트 1행. payload 는 {journeyId, completedItemCount, totalItemCount} 3키다. */
    static EventLog journeyCompleted(String userId, String sessionIdOrNull, UUID journeyId,
            int completedItemCount, int totalItemCount) {
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("journeyId", journeyId.toString());
        payload.put("completedItemCount", completedItemCount);
        payload.put("totalItemCount", totalItemCount);
        return EventLog.of(userId, sessionIdOrNull, journeyId, JOURNEY_COMPLETED_EVENT_TYPE,
                JSON_MAPPER.writeValueAsString(payload));
    }
}
