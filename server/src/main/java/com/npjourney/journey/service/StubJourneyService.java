package com.npjourney.journey.service;

import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.session.service.SessionConditionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

/**
 * JRN-01 2주차 스텁. 세션 존재·소유권만 확인하고 고정 응답을 돌려준다. DB 에 쓰지 않으며 트랜잭션이 없다.
 * orchestration 슬라이스가 JourneyOrchestrator 로 교체하면서 삭제한다.
 */
@Service
@RequiredArgsConstructor
public class StubJourneyService {

    private final SessionConditionService sessionConditionService;

    public JourneyResponseDto create(String sessionId) {
        sessionConditionService.getOwnedSession(sessionId);
        return StubJourneyFactory.naejangsanDayTrip();
    }
}
