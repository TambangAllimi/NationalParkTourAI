package com.npjourney.record.service;

import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.record.dto.TravelStoryResponseDto;
import com.npjourney.record.dto.VisitLogDto;
import com.npjourney.record.repository.PhotoRepository;
import com.npjourney.record.repository.TravelStoryRepository;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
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
        throw new UnsupportedOperationException("S4");
    }

    @Transactional
    public TravelStoryResponseDto updateContent(UUID journeyId, String content) {
        throw new UnsupportedOperationException("S4");
    }

    @Transactional
    public TravelStoryResponseDto rate(UUID journeyId, Integer rating, Boolean reuseIntent) {
        throw new UnsupportedOperationException("S4");
    }

    @Transactional
    public TravelStoryResponseDto saveDiary(UUID journeyId, String diaryContent) {
        throw new UnsupportedOperationException("S4");
    }

    /** STY-01 tx1(읽기 전용): 404 → 403 → 409(본문 있음) → 방문 기록 조립 → 400(근거 없음). */
    public VisitLogDto prepareGeneration(UUID journeyId) {
        throw new UnsupportedOperationException("S4");
    }

    /** STY-01 tx2: Journey 잠금 후 다시 확인(404·403·409)하고 본문을 저장한다. 일기만 있던 행이면 그 행에 채운다. */
    @Transactional
    public TravelStoryResponseDto saveGenerated(UUID journeyId, String content) {
        throw new UnsupportedOperationException("S4");
    }
}
