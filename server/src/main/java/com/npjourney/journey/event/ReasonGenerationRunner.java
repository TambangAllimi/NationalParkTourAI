package com.npjourney.journey.event;

import com.npjourney.common.config.AsyncConfig;
import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.JourneyTimingDto;
import com.npjourney.journey.service.JourneyCreatedEvent;
import com.npjourney.journey.service.JourneyEditedEvent;
import com.npjourney.journey.service.JourneyService;
import com.npjourney.journey.service.ReasonFailureCause;
import com.npjourney.pipeline.dto.ReasonResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.port.ReasonGeneration;
import jakarta.annotation.PreDestroy;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.stereotype.Component;

/**
 * Step E 후속 실행기. 스냅샷으로 타임라인을 만들고 포트를 트랜잭션 밖 가상 스레드에서 호출해 호출자 타임아웃을 건 뒤,
 * 성공이면 DONE, 그 밖의 모든 경우는 원인과 함께 FAILED 로 기록한다. 예외를 밖으로 던지지 않는다.
 */
@Slf4j
@Component
public class ReasonGenerationRunner {

    public static final int MAX_REASON_LENGTH = 500;

    private static final int DEFAULT_STAY_MIN = 0;
    private static final String NO_ERROR_TYPE = "none";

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
        long startedNanos = System.nanoTime();
        try {
            Map<Integer, String> reasons = generateReasons(event.snapshot());
            saveReasons(event, reasons);
            log.info("journey.reason.done journeyId={} status=DONE elapsedMs={} applied={} total={}",
                    event.journeyId(), elapsedMillis(startedNanos), reasons.size(), event.snapshot().items().size());
        }
        catch (StepFailure failure) {
            recordFailure(event, failure.failureCause(), failure.error(), elapsedMillis(startedNanos));
        }
        catch (RuntimeException unexpected) {
            recordFailure(event, ReasonFailureCause.PORT_ERROR, unexpected, elapsedMillis(startedNanos));
        }
    }

    /**
     * 같은 Journey 의 최신 편집 리비전을 기록한다(더 큰 값만 반영). 리스너가 runEdited 제출 직전에 부르며 비동기가 아니다.
     */
    public void noteEditRevision(UUID journeyId, long revision) {
        throw new UnsupportedOperationException("edit: S4 에서 구현");
    }

    /**
     * 편집 후 Step E. 전체 타임라인으로 포트를 1회 호출하고 재생성 대상 itemId 의 이유만 저장한다.
     * 최신 리비전이 아니면 결과를 폐기한다. 예외를 밖으로 던지지 않는다.
     */
    @Async(AsyncConfig.STEP_E_EXECUTOR)
    public void runEdited(JourneyEditedEvent event) {
        throw new UnsupportedOperationException("edit: S4 에서 구현");
    }

    /** 스냅샷을 Step E 입력으로 바꾼다. 사용자·세션·출발지 정보는 넣지 않는다. */
    static TimelineDto toTimeline(JourneyResponseDto snapshot) {
        JourneyTimingDto timing = Objects.requireNonNull(snapshot.timing(), "timing");
        List<TimelineSlotDto> slots = snapshot.items().stream().map(ReasonGenerationRunner::toSlot).toList();
        if (slots.isEmpty()) {
            throw new IllegalStateException("스냅샷에 일정 항목이 없습니다.");
        }
        OffsetDateTime returnArrival = timing.returnArrivalTime() != null
                ? timing.returnArrivalTime()
                : slots.get(slots.size() - 1).departure();
        return new TimelineDto(timing.departureTime(), timing.originTravelMin(), timing.originTravelEstimated(),
                slots, timing.returnTravelMin(), timing.returnTravelEstimated(), returnArrival);
    }

    /** 포트 출력을 신뢰하지 않고 미지의 seqNo·빈 문구를 버리고 길이를 자른다. 같은 seqNo 는 첫 값만 쓴다. */
    static Map<Integer, String> toReasonMap(List<ReasonResultDto> results, Set<Integer> knownSeqNos) {
        Map<Integer, String> reasons = new LinkedHashMap<>();
        for (ReasonResultDto result : results) {
            if (!knownSeqNos.contains(result.seqNo())) {
                continue;
            }
            String reason = result.reason().strip();
            if (reason.isEmpty()) {
                continue;
            }
            reasons.putIfAbsent(result.seqNo(), truncate(reason));
        }
        return reasons;
    }

    @PreDestroy
    void shutdownPortCallExecutor() {
        portCallExecutor.shutdownNow();
    }

    private static TimelineSlotDto toSlot(JourneyItemResponseDto item) {
        return new TimelineSlotDto(item.seqNo(), item.placeType(), item.placeRefId(), item.placeName(),
                item.category(), new GeoPointDto(item.lat(), item.lng()), item.arrivalTime(), item.departureTime(),
                Objects.requireNonNullElse(item.durationMin(), DEFAULT_STAY_MIN), item.travelTimeToNextMin(),
                item.travelEstimated(), item.source(), item.sourceUrl());
    }

    private static String truncate(String reason) {
        return reason.length() > MAX_REASON_LENGTH ? reason.substring(0, MAX_REASON_LENGTH) : reason;
    }

    private Map<Integer, String> generateReasons(JourneyResponseDto snapshot) {
        TimelineDto timeline = timelineOf(snapshot);
        List<ReasonResultDto> results = callPort(timeline);
        Set<Integer> knownSeqNos = snapshot.items().stream()
                .map(JourneyItemResponseDto::seqNo).collect(Collectors.toSet());
        Map<Integer, String> reasons = toReasonMap(results, knownSeqNos);
        if (reasons.isEmpty()) {
            throw new StepFailure(ReasonFailureCause.EMPTY_RESULT, null);
        }
        return reasons;
    }

    private static TimelineDto timelineOf(JourneyResponseDto snapshot) {
        try {
            return toTimeline(snapshot);
        }
        catch (RuntimeException unconvertible) {
            throw new StepFailure(ReasonFailureCause.INVALID_TIMELINE, unconvertible);
        }
    }

    /** 포트를 가상 스레드에서 호출하고 호출자 타임아웃을 건다. 후보 목록은 비워서 전달한다. */
    private List<ReasonResultDto> callPort(TimelineDto timeline) {
        Callable<List<ReasonResultDto>> call = () -> reasonGeneration.generate(timeline, List.of());
        Future<List<ReasonResultDto>> future = portCallExecutor.submit(call);
        try {
            List<ReasonResultDto> results = future.get(timeout.toNanos(), TimeUnit.NANOSECONDS);
            return results == null ? List.of() : results;
        }
        catch (TimeoutException timedOut) {
            future.cancel(true);
            throw new StepFailure(ReasonFailureCause.TIMEOUT, timedOut);
        }
        catch (InterruptedException interrupted) {
            future.cancel(true);
            Thread.currentThread().interrupt();
            throw new StepFailure(ReasonFailureCause.PORT_ERROR, interrupted);
        }
        catch (ExecutionException failed) {
            Throwable error = failed.getCause() == null ? failed : failed.getCause();
            throw new StepFailure(causeOf(error), error);
        }
    }

    private static ReasonFailureCause causeOf(Throwable error) {
        if (error instanceof BusinessException business && business.errorCode() == ErrorCode.LLM_CALL_FAILED) {
            return ReasonFailureCause.LLM_CALL_FAILED;
        }
        return ReasonFailureCause.PORT_ERROR;
    }

    private void saveReasons(JourneyCreatedEvent event, Map<Integer, String> reasons) {
        try {
            journeyService.updateReasons(event.journeyId(), reasons);
        }
        catch (RuntimeException saveFailure) {
            throw new StepFailure(ReasonFailureCause.SAVE_FAILED, saveFailure);
        }
    }

    /** FAILED 로 기록한다. 기록마저 실패하면 WARN 만 남기고 PENDING 으로 둔다. 예외 메시지는 남기지 않는다. */
    private void recordFailure(JourneyCreatedEvent event, ReasonFailureCause cause, Throwable error,
            long elapsedMillis) {
        String errorType = errorTypeOf(error);
        try {
            journeyService.failReasons(event.journeyId(), event.userId(), event.sessionId(), cause);
        }
        catch (RuntimeException recordFailure) {
            log.warn("journey.reason.record_failed journeyId={} cause={} errorType={}", event.journeyId(), cause,
                    errorTypeOf(recordFailure));
            log.debug("journey.reason.trace journeyId={} stage=record", event.journeyId(), recordFailure);
        }
        log.warn("journey.reason.failed journeyId={} cause={} elapsedMs={} errorType={}", event.journeyId(), cause,
                elapsedMillis, errorType);
        log.debug("journey.reason.trace journeyId={} stage=run cause={}", event.journeyId(), cause, error);
    }

    private static String errorTypeOf(Throwable error) {
        if (error == null) {
            return NO_ERROR_TYPE;
        }
        String simpleName = error.getClass().getSimpleName();
        if (error instanceof BusinessException business) {
            return simpleName + "(" + business.errorCode().name() + ")";
        }
        return simpleName;
    }

    private static long elapsedMillis(long startedNanos) {
        return TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - startedNanos);
    }

    /** 단계 실패를 원인과 함께 {@link #run} 으로 전달하는 내부 전용 예외. */
    private static final class StepFailure extends RuntimeException {

        private final ReasonFailureCause failureCause;
        private final Throwable error;

        private StepFailure(ReasonFailureCause failureCause, Throwable error) {
            super(failureCause.name());
            this.failureCause = failureCause;
            this.error = error;
        }

        ReasonFailureCause failureCause() {
            return failureCause;
        }

        Throwable error() {
            return error;
        }
    }
}
