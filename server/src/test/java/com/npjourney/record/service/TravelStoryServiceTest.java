package com.npjourney.record.service;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.npjourney.common.enums.*;
import com.npjourney.common.exception.*;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.record.entity.TravelStory;
import com.npjourney.record.repository.TravelStoryRepository;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.entity.UserProfile;
import com.npjourney.user.repository.UserProfileRepository;
import java.time.LocalDate;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

class TravelStoryServiceTest {
    private final JourneyRepository journeys = mock(JourneyRepository.class);
    private final TravelStoryRepository stories = mock(TravelStoryRepository.class);
    private final UserProfileRepository profiles = mock(UserProfileRepository.class);
    private final CurrentUserProvider users = mock(CurrentUserProvider.class);
    private final TravelStoryService service = new TravelStoryService(journeys, stories, profiles, users);
    private final UUID id = UUID.randomUUID();
    private final AppUser owner = AppUser.createGuest("owner");

    private Journey journey() {
        var journey = Journey.create(owner,null,ParkName.NAEJANGSAN,"여행",DurationType.DAY_TRIP,
                TransportType.PRIVATE_CAR, LocalDate.of(2026,10,18));
        ReflectionTestUtils.setField(journey,"journeyId",id);
        return journey;
    }

    @Test void rejectsOtherUserBeforeReadingDiary() {
        when(journeys.findWithItemsByJourneyId(id)).thenReturn(Optional.of(journey()));
        doThrow(new BusinessException(ErrorCode.FORBIDDEN)).when(users).assertOwner("owner");
        assertThatThrownBy(() -> service.get(id)).isInstanceOf(BusinessException.class);
        verifyNoInteractions(stories, profiles);
    }

    @Test void diaryUpdateDoesNotOverwriteAiContent() {
        var journey = journey();
        var story = TravelStory.create(journey,"기존 AI 본문");
        when(journeys.lockByJourneyId(id)).thenReturn(Optional.of(journey));
        when(stories.findByJourney_JourneyId(id)).thenReturn(Optional.of(story));
        when(stories.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        var result = service.saveDiary(id,"내가 직접 쓴 일기\n둘째 줄");
        assertThat(result.generatedContent()).isEqualTo("기존 AI 본문");
        assertThat(result.diaryContent()).contains("둘째 줄");
    }

    @Test void diaryCanExistWithoutGeneratedStory() {
        when(journeys.lockByJourneyId(id)).thenReturn(Optional.of(journey()));
        when(stories.findByJourney_JourneyId(id)).thenReturn(Optional.empty());
        when(stories.saveAndFlush(any())).thenAnswer(inv -> inv.getArgument(0));
        var result = service.saveDiary(id,"나의 일기");
        assertThat(result.generatedContent()).isNull();
        assertThat(result.diaryContent()).isEqualTo("나의 일기");
    }

    @Test void contextLinksProfileDiaryAndJourneyWithoutGeneratingAiContent() {
        var journey = journey();
        var profile = UserProfile.create(owner);
        profile.update(StaminaLevel.NORMAL,"힐링","한식",TransportType.PRIVATE_CAR,"자연");
        var story = TravelStory.create(journey,null);
        story.updateDiary("첫 일기");
        when(journeys.findWithItemsByJourneyId(id)).thenReturn(Optional.of(journey));
        when(stories.findByJourney_JourneyId(id)).thenReturn(Optional.of(story));
        when(profiles.findById("owner")).thenReturn(Optional.of(profile));
        var context = service.context(id);
        assertThat(context.currentProfile().foodPref()).isEqualTo("한식");
        assertThat(context.completedPlaces()).isEmpty();
        assertThat(context.diaryContent()).isEqualTo("첫 일기");
        assertThat(context.journeyId()).isEqualTo(id);
        assertThat(story.getContent()).isNull();
        verify(stories, never()).saveAndFlush(any());
    }
}
