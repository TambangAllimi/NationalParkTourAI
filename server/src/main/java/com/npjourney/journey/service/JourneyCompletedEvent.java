package com.npjourney.journey.service;

import java.util.Objects;
import java.util.UUID;

/** 종료 전이 트랜잭션 안에서 발행하는 이벤트. 커밋 후 프로필 승격의 입력(대상 사용자)을 담는다. */
public record JourneyCompletedEvent(UUID journeyId, String userId) {

    public JourneyCompletedEvent {
        Objects.requireNonNull(journeyId, "journeyId");
        Objects.requireNonNull(userId, "userId");
    }
}
