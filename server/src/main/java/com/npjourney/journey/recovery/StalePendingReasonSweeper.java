package com.npjourney.journey.recovery;

import com.npjourney.journey.service.JourneyService;
import java.time.Clock;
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
    }

    /** 처리한(FAILED 로 바꾼) 건수를 돌려준다. */
    public int sweep() {
        throw new UnsupportedOperationException("not implemented");
    }
}
