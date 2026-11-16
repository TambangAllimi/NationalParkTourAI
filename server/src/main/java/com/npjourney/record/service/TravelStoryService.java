package com.npjourney.record.service;

import com.npjourney.common.enums.MatchStatus;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.record.dto.TravelStoryResponseDto;
import com.npjourney.record.dto.VisitLogDto;
import com.npjourney.record.entity.Photo;
import com.npjourney.record.entity.TravelStory;
import com.npjourney.record.repository.PhotoRepository;
import com.npjourney.record.repository.TravelStoryRepository;
import com.npjourney.user.entity.AppUser;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * 여행기 조회·수정·평가·일기(STY-02~05)와 STY-01 의 두 트랜잭션(prepareGeneration = tx1, saveGenerated = tx2).
 * 쓰기는 모두 Journey 행 잠금으로 시작해 직렬화한다. 확인 순서는 404 → 403 → 여행기 상태.
 */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class TravelStoryService {

    static final String NO_RECORDS_MESSAGE =
            "여행 기록(매칭된 사진·완료한 장소·메모·일기)이 없어 여행기를 만들 수 없습니다.";

    private final JourneyRepository journeys;
    private final TravelStoryRepository stories;
    private final PhotoRepository photos;
    private final CurrentUserProvider users;

    public TravelStoryResponseDto get(UUID journeyId) {
        ownedForRead(journeyId);
        return TravelStoryResponseDto.from(existingStory(journeyId), journeyId);
    }

    @Transactional
    public TravelStoryResponseDto updateContent(UUID journeyId, String content) {
        ownedForWrite(journeyId);
        TravelStory story = stories.findByJourney_JourneyId(journeyId)
                .filter(TravelStory::hasContent)
                .orElseThrow(() -> new BusinessException(ErrorCode.TRAVEL_STORY_NOT_FOUND));
        story.updateContent(content);
        return TravelStoryResponseDto.from(stories.saveAndFlush(story), journeyId);
    }

    @Transactional
    public TravelStoryResponseDto rate(UUID journeyId, Integer rating, Boolean reuseIntent) {
        ownedForWrite(journeyId);
        TravelStory story = existingStory(journeyId);
        story.rate(rating == null ? null : rating.shortValue(), reuseIntent);
        return TravelStoryResponseDto.from(stories.saveAndFlush(story), journeyId);
    }

    /** 행이 없으면 본문 없는 새 행을 만든다(PR #8 동작 유지). */
    @Transactional
    public TravelStoryResponseDto saveDiary(UUID journeyId, String diaryContent) {
        Journey journey = ownedForWrite(journeyId);
        TravelStory story = stories.findByJourney_JourneyId(journeyId)
                .orElseGet(() -> TravelStory.create(journey, null));
        story.updateDiary(diaryContent);
        return TravelStoryResponseDto.from(stories.saveAndFlush(story), journeyId);
    }

    /** STY-01 tx1(읽기 전용): 404 → 403 → 409(본문 있음) → 방문 기록 조립 → 400(근거 없음). */
    public VisitLogDto prepareGeneration(UUID journeyId) {
        Journey journey = journeys.findWithItemsByJourneyId(journeyId)
                .orElseThrow(() -> new BusinessException(ErrorCode.JOURNEY_NOT_FOUND));
        assertOwner(journey);
        Optional<TravelStory> story = stories.findByJourney_JourneyId(journeyId);
        if (story.filter(TravelStory::hasContent).isPresent()) {
            throw new BusinessException(ErrorCode.DUPLICATE_STORY);
        }
        // 항목을 먼저 읽었으므로 photo.journeyItem 은 이미 관리 중인 엔티티로 해석된다(추가 쿼리 없음).
        List<Photo> matchedPhotos = photos.findByJourney_JourneyIdAndMatchStatusNot(journeyId, MatchStatus.UNMATCHED);
        String diary = story.map(TravelStory::getDiaryContent).orElse(null);
        VisitLogDto visitLog = VisitLogAssembler.assemble(journey, matchedPhotos, diary);
        if (visitLog.isEmpty()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, NO_RECORDS_MESSAGE);
        }
        return visitLog;
    }

    /** STY-01 tx2: Journey 잠금 후 다시 확인(404·403·409)하고 본문을 저장한다. 일기만 있던 행이면 그 행에 채운다. */
    @Transactional
    public TravelStoryResponseDto saveGenerated(UUID journeyId, String content) {
        Journey journey = ownedForWrite(journeyId);
        Optional<TravelStory> existing = stories.findByJourney_JourneyId(journeyId);
        if (existing.filter(TravelStory::hasContent).isPresent()) {
            throw new BusinessException(ErrorCode.DUPLICATE_STORY);
        }
        TravelStory target = existing.orElseGet(() -> TravelStory.create(journey, null));
        target.updateContent(content);
        try {
            return TravelStoryResponseDto.from(stories.saveAndFlush(target), journeyId);
        } catch (DataIntegrityViolationException e) {
            // journey_id UNIQUE 방어. Journey 잠금으로 정상 경로에서는 일어나지 않는다.
            throw new BusinessException(ErrorCode.DUPLICATE_STORY);
        }
    }

    private Journey ownedForRead(UUID journeyId) {
        Journey journey = journeys.findById(journeyId)
                .orElseThrow(() -> new BusinessException(ErrorCode.JOURNEY_NOT_FOUND));
        assertOwner(journey);
        return journey;
    }

    /** 쓰기 경로: Journey 행 PESSIMISTIC_WRITE 잠금으로 STY-01 tx2·03·04·05 를 직렬화한다. */
    private Journey ownedForWrite(UUID journeyId) {
        Journey journey = journeys.lockByJourneyId(journeyId)
                .orElseThrow(() -> new BusinessException(ErrorCode.JOURNEY_NOT_FOUND));
        assertOwner(journey);
        return journey;
    }

    /** 소유자가 없는 Journey 는 assertOwner(null) 로 403 이 된다. */
    private void assertOwner(Journey journey) {
        AppUser owner = journey.getUser();
        users.assertOwner(owner == null ? null : owner.getUserId());
    }

    /** 본문·일기가 모두 없는 빈 행은 없는 것으로 본다. */
    private TravelStory existingStory(UUID journeyId) {
        return stories.findByJourney_JourneyId(journeyId)
                .filter(story -> !story.isEmpty())
                .orElseThrow(() -> new BusinessException(ErrorCode.TRAVEL_STORY_NOT_FOUND));
    }
}
