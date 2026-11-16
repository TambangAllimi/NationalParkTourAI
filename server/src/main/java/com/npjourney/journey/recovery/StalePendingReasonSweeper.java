package com.npjourney.journey.recovery;

import com.npjourney.journey.dto.StalePendingJourneyDto;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.journey.service.ReasonFailureCause;
import java.time.Clock;
import java.time.OffsetDateTime;
import java.util.List;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

/** 기동 직후 1회, 오래된 PENDING 추천 이유를 FAILED 로 정리한다. 예외를 밖으로 던지지 않아 기동을 막지 않는다. */
@Slf4j
@Component
@RequiredArgsConstructor
public class StalePendingReasonSweeper {

    public static final int STALE_PENDING_MIN = 5;

    private final JourneyService journeyService;
    private final Clock clock;

    @EventListener(ApplicationReadyEvent.class)
    public void onApplicationReady() {
        try {
            sweep();
        }
        catch (RuntimeException failure) {
            log.warn("journey.reason.stale_sweep_failed errorType={}", failure.getClass().getSimpleName());
        }
    }

    /** 처리한(FAILED 로 바꾼) 건수를 돌려준다. 조회가 실패하면 0 이고, 한 건의 실패는 나머지를 막지 않는다. */
    public int sweep() {
        OffsetDateTime cutoff = OffsetDateTime.now(clock).minusMinutes(STALE_PENDING_MIN);
        List<StalePendingJourneyDto> stale;
        try {
            stale = journeyService.findStalePendingReasons(cutoff);
        }
        catch (RuntimeException lookupFailure) {
            log.warn("journey.reason.stale_sweep_failed errorType={}", lookupFailure.getClass().getSimpleName());
            return 0;
        }
        int swept = 0;
        for (StalePendingJourneyDto target : stale) {
            if (failOne(target)) {
                swept++;
            }
        }
        log.info("journey.reason.stale_swept count={} staleMin={} cutoff={}", swept, STALE_PENDING_MIN, cutoff);
        return swept;
    }

    private boolean failOne(StalePendingJourneyDto target) {
        try {
            journeyService.failEditedReasons(target.journeyId(), target.userIdOrNull(), target.sessionIdOrNull(),
                    ReasonFailureCause.STALE_PENDING);
        }
        catch (RuntimeException recordFailure) {
            log.warn("journey.reason.record_failed journeyId={} cause={} errorType={}", target.journeyId(),
                    ReasonFailureCause.STALE_PENDING, recordFailure.getClass().getSimpleName());
            return false;
        }
        log.warn("journey.reason.failed journeyId={} cause={} source=startup_sweep", target.journeyId(),
                ReasonFailureCause.STALE_PENDING);
        return true;
    }
}
