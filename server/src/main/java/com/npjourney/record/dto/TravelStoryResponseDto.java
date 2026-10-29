package com.npjourney.record.dto;

import com.npjourney.record.entity.TravelStory;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.UUID;

/** STY-01~05 응답 data(계약 8키). 시각은 Asia/Seoul(+09:00) 오프셋으로 내보낸다. */
public record TravelStoryResponseDto(
        Long storyId,
        UUID journeyId,
        String content,
        String diaryContent,
        Integer rating,
        Boolean reuseIntent,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {

    private static final ZoneId RESPONSE_ZONE = ZoneId.of("Asia/Seoul");

    public static TravelStoryResponseDto from(TravelStory story, UUID journeyId) {
        Short rating = story.getRating();
        return new TravelStoryResponseDto(
                story.getStoryId(),
                journeyId,
                story.getContent(),
                story.getDiaryContent(),
                rating == null ? null : rating.intValue(),
                story.getReuseIntent(),
                inResponseZone(story.getCreatedAt()),
                inResponseZone(story.getUpdatedAt()));
    }

    private static OffsetDateTime inResponseZone(OffsetDateTime time) {
        return time == null ? null : time.atZoneSameInstant(RESPONSE_ZONE).toOffsetDateTime();
    }
}
