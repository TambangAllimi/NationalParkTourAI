package com.npjourney.journey.event;

import com.npjourney.common.config.AsyncConfig;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.service.JourneyCreatedEvent;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.pipeline.dto.ReasonResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.port.ReasonGeneration;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Step E 후속 실행기. 스냅샷으로 타임라인을 만들고 포트를 트랜잭션 밖 가상 스레드에서 호출해 호출자 타임아웃을 건 뒤,
 * 성공이면 DONE, 그 밖의 모든 경우는 원인과 함께 FAILED 로 기록한다. 예외를 밖으로 던지지 않는다.
 */
@Component
public class ReasonGenerationRunner {

    public static final int MAX_REASON_LENGTH = 500;

    private final ReasonGeneration reasonGeneration;
    private final JourneyService journeyService;
    private final Duration timeout;
    private final ExecutorService portCallExecutor = Executors.newVirtualThreadPerTaskExecutor();

    public ReasonGenerationRunner(ReasonGeneration reasonGeneration, JourneyService journeyService,
            @Value("${app.journey.reason-timeout:PT30S}") Duration timeout) {
        this.reasonGeneration = reasonGeneration;
        this.journeyService = journeyService;
        this.timeout = timeout;
    }

    @Async(AsyncConfig.STEP_E_EXECUTOR)
    public void run(JourneyCreatedEvent event) {
        throw new UnsupportedOperationException("S4");
    }

    /** 스냅샷을 Step E 입력으로 바꾼다. 사용자·세션·출발지 정보는 넣지 않는다. */
    static TimelineDto toTimeline(JourneyResponseDto snapshot) {
        throw new UnsupportedOperationException("S4");
    }

    /** 포트 출력을 신뢰하지 않고 미지의 seqNo·빈 문구를 버리고 길이를 자른다. */
    static Map<Integer, String> toReasonMap(List<ReasonResultDto> results, Set<Integer> knownSeqNos) {
        throw new UnsupportedOperationException("S4");
    }

    @PreDestroy
    void shutdownPortCallExecutor() {
        portCallExecutor.shutdownNow();
    }
}
