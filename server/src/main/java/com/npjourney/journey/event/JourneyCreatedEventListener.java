package com.npjourney.journey.event;

import com.npjourney.journey.service.JourneyCreatedEvent;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.journey.service.ReasonFailureCause;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Journey 저장 커밋 직후 요청 스레드에서 Step E 를 실행기에 제출만 한다.
 * 제출이 거절돼도 예외를 던지지 않고 FAILED 로 기록해 JRN-01 응답(201)을 지킨다.
 */
@Slf4j
@Component
@RequiredArgsConstructor
public class JourneyCreatedEventListener {

    private final ReasonGenerationRunner runner;
    private final JourneyService journeyService;

    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onJourneyCreated(JourneyCreatedEvent event) {
        try {
            runner.run(event);
        }
        catch (RuntimeException submissionFailure) {
            log.warn("journey.reason.rejected journeyId={} cause={}", event.journeyId(),
                    ReasonFailureCause.EXECUTOR_REJECTED);
            log.debug("journey.reason.trace journeyId={} stage=submit", event.journeyId(), submissionFailure);
            recordRejection(event);
        }
    }

    /** 거절을 FAILED 로 기록한다(best-effort). 기록마저 실패하면 WARN 만 남기고 상태는 PENDING 으로 둔다. */
    private void recordRejection(JourneyCreatedEvent event) {
        try {
            journeyService.failReasons(event.journeyId(), event.userId(), event.sessionId(),
                    ReasonFailureCause.EXECUTOR_REJECTED);
        }
        catch (RuntimeException recordFailure) {
            log.warn("journey.reason.record_failed journeyId={} cause={} errorType={}", event.journeyId(),
                    ReasonFailureCause.EXECUTOR_REJECTED, recordFailure.getClass().getSimpleName());
            log.debug("journey.reason.trace journeyId={} stage=record", event.journeyId(), recordFailure);
        }
    }
}
