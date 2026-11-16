package com.npjourney.record.dto;

import com.npjourney.user.dto.UserProfileResponseDto;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/** Current profile is preference context, never evidence that a place was actually visited. */
public record StoryContextDto(UUID journeyId, String userId, String title, LocalDate startDate,
        UserProfileResponseDto currentProfile, String journeyMemo, String diaryContent,
        List<VisitedPlace> completedPlaces) {
    public record VisitedPlace(Long itemId, int sequence, String name,
            OffsetDateTime scheduledArrival, OffsetDateTime scheduledDeparture) { }
}
