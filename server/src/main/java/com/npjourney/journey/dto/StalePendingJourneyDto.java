package com.npjourney.journey.dto;

import java.util.UUID;

/** 오래된 PENDING 정리 대상 1건. 소유자·세션이 없으면 각각 null 이다. */
public record StalePendingJourneyDto(UUID journeyId, String userIdOrNull, String sessionIdOrNull) {
}
