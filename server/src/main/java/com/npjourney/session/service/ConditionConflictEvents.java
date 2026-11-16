package com.npjourney.session.service;

import com.npjourney.record.entity.EventLog;
import com.npjourney.session.policy.ConditionConflict;
import java.util.LinkedHashMap;
import java.util.Map;
import tools.jackson.databind.json.JsonMapper;

/**
 * 병합 충돌 1건을 event_log(condition_conflict) 1행으로 만든다. EventLog 엔티티를 쓰므로 순수 계산 패키지(policy)가 아니라 service 에 둔다.
 * payload 는 {sessionId, field, formValue, extractedValue} 4키 JSON 이며 Jackson 으로 직렬화한다.
 */
public final class ConditionConflictEvents {

    public static final String EVENT_TYPE = "condition_conflict";

    private static final JsonMapper JSON_MAPPER = JsonMapper.builder().build();

    private ConditionConflictEvents() {
    }

    public static EventLog of(String userId, String sessionId, ConditionConflict conflict) {
        Map<String, String> payload = new LinkedHashMap<>();
        payload.put("sessionId", sessionId);
        payload.put("field", conflict.field());
        payload.put("formValue", conflict.formValue());
        payload.put("extractedValue", conflict.extractedValue());
        return EventLog.of(userId, sessionId, null, EVENT_TYPE, JSON_MAPPER.writeValueAsString(payload));
    }
}
