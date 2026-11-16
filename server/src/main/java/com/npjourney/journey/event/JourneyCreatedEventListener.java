package com.npjourney.journey.event;

import com.npjourney.journey.service.JourneyCompletedEvent;
import com.npjourney.journey.service.JourneyCreatedEvent;
import com.npjourney.journey.service.JourneyEditedEvent;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.journey.service.ProfilePromotionService;
import com.npjourney.journey.service.ReasonFailureCause;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.stereotype.Component;
import org.springframework.transaction.event.TransactionPhase;
import org.springframework.transaction.event.TransactionalEventListener;

/**
 * Journey 저장 커밋 직후 요청 스레드에서 Step E 를 실행기에 제출만 한다.
 * 제출이 거절돼도 예외를 던지지 않고 FAILED 로 기록해 JRN-01 응답(201)을 지킨다.
 */
@Slf4j
@Component
public class JourneyCreatedEventListener {

    private final ReasonGenerationRunner runner;
    private final JourneyService journeyService;
    private final ProfilePromotionService profilePromotionService;

    @Autowired
    public JourneyCreatedEventListener(ReasonGenerationRunner runner, JourneyService journeyService,
            ProfilePromotionService profilePromotionService) {
        this.runner = runner;
        this.journeyService = journeyService;
        this.profilePromotionService = profilePromotionService;
    }

    public JourneyCreatedEventListener(ReasonGenerationRunner runner, JourneyService journeyService) {
        this(runner, journeyService, null);
    }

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

    /**
     * 편집 적용 커밋 직후 편집 후 Step E 를 실행기에 제출만 한다. 예외를 던지지 않으며 제출이 거절되면
     * failEditedReasons(EXECUTOR_REJECTED) 를 best-effort 로 기록한다.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onJourneyEdited(JourneyEditedEvent event) {
        try {
            runner.noteEditRevision(event.journeyId(), event.revision());
            runner.runEdited(event);
        }
        catch (RuntimeException submissionFailure) {
            log.warn("journey.reason.rejected journeyId={} cause={} edit=true revision={}", event.journeyId(),
                    ReasonFailureCause.EXECUTOR_REJECTED, event.revision());
            log.debug("journey.reason.trace journeyId={} stage=submit edit=true", event.journeyId(),
                    submissionFailure);
            recordEditedRejection(event);
        }
    }

    /**
     * 종료 전이 커밋 직후 프로필 승격을 시도한다. 종료 응답은 이미 성공이므로 어떤 RuntimeException 도 던지지 않고
     * WARN 한 줄(예외 클래스 단순명만)로 남긴다. 승격 서비스 없이 만든 2인자 경로는 IllegalStateException 으로 같은 처리를 받는다.
     */
    @TransactionalEventListener(phase = TransactionPhase.AFTER_COMMIT)
    public void onJourneyCompleted(JourneyCompletedEvent event) {
        try {
            if (profilePromotionService == null) {
                throw new IllegalStateException("ProfilePromotionService is not configured");
            }
            if (profilePromotionService.promote(event.userId())) {
                log.info("journey.profile_promotion.applied journeyId={}", event.journeyId());
            }
        }
        catch (RuntimeException failure) {
            log.warn("journey.profile_promotion.failed journeyId={} errorType={}", event.journeyId(),
                    failure.getClass().getSimpleName());
            log.debug("journey.profile_promotion.trace journeyId={}", event.journeyId(), failure);
        }
    }

    /** 편집 후 Step E 거절을 기록한다(best-effort). 기록마저 실패하면 WARN 만 남기고 상태는 그대로 둔다. */
    private void recordEditedRejection(JourneyEditedEvent event) {
        try {
            journeyService.failEditedReasons(event.journeyId(), event.userId(), event.sessionId(),
                    ReasonFailureCause.EXECUTOR_REJECTED);
        }
        catch (RuntimeException recordFailure) {
            log.warn("journey.reason.record_failed journeyId={} cause={} errorType={} edit=true", event.journeyId(),
                    ReasonFailureCause.EXECUTOR_REJECTED, recordFailure.getClass().getSimpleName());
            log.debug("journey.reason.trace journeyId={} stage=record edit=true", event.journeyId(), recordFailure);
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
