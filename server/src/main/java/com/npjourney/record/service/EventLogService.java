package com.npjourney.record.service;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.record.dto.EventLogRequestDto;
import com.npjourney.record.entity.EventLog;
import com.npjourney.record.repository.EventLogRepository;
import com.npjourney.session.service.SessionConditionService;
import com.npjourney.user.entity.AppUser;
import java.nio.charset.StandardCharsets;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/** EVT-01: 화면에서 일어난 사용자 행동을 event_log 에 남긴다(분석·추천 가중치용). */
@Service
@Transactional
@RequiredArgsConstructor
public class EventLogService {

    static final int MAX_PAYLOAD_BYTES = 4096;

    private static final String PAYLOAD_NOT_OBJECT_MESSAGE = "payload: JSON 객체여야 합니다.";
    private static final String PAYLOAD_TOO_LARGE_MESSAGE = "payload: 4KB 이하여야 합니다.";

    private final EventLogRepository eventLogRepository;
    private final JourneyRepository journeyRepository;
    private final SessionConditionService sessionConditionService;
    private final CurrentUserProvider currentUserProvider;

    /** 검사 순서: payload(400) → 세션(404·403) → Journey(404·403). payload 내용은 로그에 남기지 않는다. */
    public void record(EventLogRequestDto request) {
        String userId = currentUserProvider.require().userId();
        String payloadOrNull = toValidatedPayload(request.payload());
        if (request.sessionId() != null) {
            sessionConditionService.getOwnedSession(request.sessionId());
        }
        if (request.journeyId() != null) {
            assertJourneyOwned(request.journeyId());
        }
        eventLogRepository.save(EventLog.of(userId, request.sessionId(), request.journeyId(),
                request.eventType(), payloadOrNull));
    }

    /** null 과 JSON null 리터럴은 null 로 저장한다. 그 밖에는 객체이고 UTF-8 4KB 이하여야 한다. */
    private String toValidatedPayload(JsonNode payload) {
        if (payload == null || payload.isNull()) {
            return null;
        }
        if (!payload.isObject()) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, PAYLOAD_NOT_OBJECT_MESSAGE);
        }
        String json = payload.toString();
        if (json.getBytes(StandardCharsets.UTF_8).length > MAX_PAYLOAD_BYTES) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, PAYLOAD_TOO_LARGE_MESSAGE);
        }
        return json;
    }

    private void assertJourneyOwned(UUID journeyId) {
        Journey journey = journeyRepository.findById(journeyId)
                .orElseThrow(() -> new BusinessException(ErrorCode.JOURNEY_NOT_FOUND));
        AppUser owner = journey.getUser();
        currentUserProvider.assertOwner(owner == null ? null : owner.getUserId());
    }
}
