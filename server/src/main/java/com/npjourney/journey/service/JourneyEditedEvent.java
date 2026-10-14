package com.npjourney.journey.service;

import com.npjourney.journey.dto.JourneyResponseDto;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

/**
 * 편집 적용 트랜잭션 안에서 발행하는 이벤트. 커밋 후 Step E 후속 실행의 입력을 담는다.
 * revision 은 이 편집이 남긴 journey_edit_log 의 id 이고, targetItemIds 는 이유를 다시 만들 항목이다(비어 있지 않음).
 * sessionId 는 세션이 없으면 null 이다.
 */
public record JourneyEditedEvent(
        UUID journeyId,
        String userId,
        String sessionId,
        long revision,
        JourneyResponseDto snapshot,
        Set<Long> targetItemIds) {

    public JourneyEditedEvent {
        Objects.requireNonNull(journeyId, "journeyId");
        Objects.requireNonNull(userId, "userId");
        Objects.requireNonNull(snapshot, "snapshot");
        targetItemIds = Set.copyOf(Objects.requireNonNull(targetItemIds, "targetItemIds"));
    }
}
