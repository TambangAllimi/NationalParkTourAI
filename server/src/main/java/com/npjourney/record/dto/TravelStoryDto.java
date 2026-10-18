package com.npjourney.record.dto;

import java.time.OffsetDateTime;
import java.util.UUID;

public record TravelStoryDto(Long storyId, UUID journeyId, String diaryContent,
        String generatedContent, OffsetDateTime updatedAt) { }
