package com.npjourney.journey.event;

import com.npjourney.journey.service.JourneyCreatedEvent;
import com.npjourney.journey.service.JourneyService;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Journey 저장 커밋 직후 요청 스레드에서 Step E 를 실행기에 제출만 한다.
 * 제출이 거절돼도 예외를 던지지 않고 FAILED 로 기록해 JRN-01 응답(201)을 지킨다.
 */
@Component
@RequiredArgsConstructor
public class JourneyCreatedEventListener {

    private final ReasonGenerationRunner runner;
    private final JourneyService journeyService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onJourneyCreated(JourneyCreatedEvent event) {
        throw new UnsupportedOperationException("S4");
    }
}
