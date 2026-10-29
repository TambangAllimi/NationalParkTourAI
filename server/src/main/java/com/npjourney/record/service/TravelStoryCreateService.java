package com.npjourney.record.service;

import com.npjourney.record.dto.TravelStoryResponseDto;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * STY-01 흐름: tx1(확인·방문 기록 조립) → 트랜잭션 밖 Step F 1회 → tx2(Journey 잠금 후 저장).
 * LLM 호출 동안 커넥션·잠금을 잡지 않도록 이 클래스에는 트랜잭션을 두지 않는다(SES-02 와 같은 분리).
 */
@Service
@RequiredArgsConstructor
public class TravelStoryCreateService {

    private final TravelStoryService storyService;
    private final StoryGeneration storyGeneration;

    public TravelStoryResponseDto create(UUID journeyId) {
        throw new UnsupportedOperationException("S4");
    }
}
