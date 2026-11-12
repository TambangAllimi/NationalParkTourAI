package com.npjourney.record.service;

import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.record.dto.EventLogRequestDto;
import com.npjourney.record.repository.EventLogRepository;
import com.npjourney.session.service.SessionConditionService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** EVT-01: 화면에서 일어난 사용자 행동을 event_log 에 남긴다(분석·추천 가중치용). */
@Service
@Transactional
@RequiredArgsConstructor
public class EventLogService {

    static final int MAX_PAYLOAD_BYTES = 4096;

    private final EventLogRepository eventLogRepository;
    private final JourneyRepository journeyRepository;
    private final SessionConditionService sessionConditionService;
    private final CurrentUserProvider currentUserProvider;

    public void record(EventLogRequestDto request) {
        throw new UnsupportedOperationException("S4 에서 구현");
    }
}
