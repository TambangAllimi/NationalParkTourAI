package com.npjourney.journey.service;

import com.npjourney.record.entity.EventLog;
import java.util.UUID;

/**
 * 추천 이유 생성 실패 1건을 event_log(reason_generation_failed) 1행으로 만든다.
 * payload 는 {journeyId, cause} 2키 JSON 이며 예외 메시지·사용자 식별 값은 넣지 않는다.
 */
public final class ReasonGenerationEvents {

    public static final String EVENT_TYPE = "reason_generation_failed";

    private ReasonGenerationEvents() {
    }

    public static EventLog failed(String userId, String sessionId, UUID journeyId, ReasonFailureCause cause) {
        throw new UnsupportedOperationException("S4");
    }
}
