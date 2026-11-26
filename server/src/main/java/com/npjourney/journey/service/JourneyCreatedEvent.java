package com.npjourney.journey.service;

import com.npjourney.journey.dto.JourneyResponseDto;
import java.util.Objects;
import java.util.UUID;

/** Journey 저장 트랜잭션 안에서 발행하는 이벤트. 커밋 후 Step E 후속 실행의 입력(응답 스냅샷)을 담는다. */
public record JourneyCreatedEvent(UUID journeyId, String userId, String sessionId, JourneyResponseDto snapshot) {

    public JourneyCreatedEvent {
        Objects.requireNonNull(journeyId, "journeyId");
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(sessionId, "sessionId");
        Objects.requireNonNull(snapshot, "snapshot");
    }
}
