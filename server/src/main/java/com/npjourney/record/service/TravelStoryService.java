package com.npjourney.record.service;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.record.dto.StoryContextDto;
import com.npjourney.record.dto.TravelStoryDto;
import com.npjourney.record.entity.TravelStory;
import com.npjourney.record.repository.TravelStoryRepository;
import com.npjourney.user.dto.UserProfileResponseDto;
import com.npjourney.user.repository.UserProfileRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TravelStoryService {
    private final JourneyRepository journeys;
    private final TravelStoryRepository stories;
    private final UserProfileRepository profiles;
    private final CurrentUserProvider users;

    public TravelStoryDto get(UUID id) {
        owned(id, false);
        return stories.findByJourney_JourneyId(id).map(story -> dto(story, id))
                .orElseGet(() -> new TravelStoryDto(null, id, null, null, null));
    }

    @Transactional
    public TravelStoryDto saveDiary(UUID id, String diary) {
        if (diary != null && diary.length() > 10000) throw new BusinessException(ErrorCode.INVALID_REQUEST);
        Journey journey = owned(id, true); // Serializes first-story creation and concurrent diary updates.
        TravelStory story = stories.findByJourney_JourneyId(id).orElseGet(() -> TravelStory.create(journey, null));
        story.updateDiary(diary);
        return dto(stories.saveAndFlush(story), id);
    }

    public StoryContextDto context(UUID id) { return contextOf(owned(id, false)); }

    private StoryContextDto contextOf(Journey journey) {
        String userId = journey.getUser().getUserId();
        var profile = profiles.findById(userId).map(UserProfileResponseDto::from).orElseGet(UserProfileResponseDto::empty);
        String diary = stories.findByJourney_JourneyId(journey.getJourneyId()).map(TravelStory::getDiaryContent).orElse(null);
        var completed = journey.getItems().stream().filter(item -> item.isCompleted())
                .map(item -> new StoryContextDto.VisitedPlace(item.getItemId(), item.getSeqNo(), item.getPlaceName(),
                        item.getArrivalTime(), item.getDepartureTime())).toList();
        return new StoryContextDto(journey.getJourneyId(), userId, journey.getTitle(), journey.getStartDate(),
                profile, journey.getMemo(), diary, completed);
    }

    private Journey owned(UUID id, boolean lock) {
        Journey journey = (lock ? journeys.lockByJourneyId(id) : journeys.findWithItemsByJourneyId(id))
                .orElseThrow(() -> new BusinessException(ErrorCode.JOURNEY_NOT_FOUND));
        users.assertOwner(journey.getUser() == null ? null : journey.getUser().getUserId());
        return journey;
    }

    private static TravelStoryDto dto(TravelStory story, UUID id) {
        return new TravelStoryDto(story.getStoryId(), id, story.getDiaryContent(), story.getContent(), story.getUpdatedAt());
    }
}
