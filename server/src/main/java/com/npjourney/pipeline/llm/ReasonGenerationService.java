package com.npjourney.pipeline.llm;

import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.ReasonResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.llm.ReasonResponseParser.ParsedReason;
import com.npjourney.pipeline.port.ReasonGeneration;
import java.time.Clock;
import java.time.Duration;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Service;

/**
 * {@link ReasonGeneration} 실구현: Step E(추천 이유 생성). 슬롯마다 일정 사실만 담은 프롬프트로 LLM 을 1회씩
 * 순차 호출하고({@link ReasonPrompts}), 응답은 {@link ReasonResponseParser} 가 검증해 통과한 슬롯만 돌려준다.
 * 호출은 시간 예산(호출자 타임아웃 − {@link #SAFETY_MARGIN}) 안에서만 시작한다.
 * 트랜잭션을 열지 않는다. 로그에는 개수·시간·중단 사유만 남긴다(프롬프트·응답·문장 없음).
 */
@Slf4j
@Service
@Profile("!fake")
public class ReasonGenerationService implements ReasonGeneration {

    static final Duration SAFETY_MARGIN = Duration.ofSeconds(2);

    private final LlmClient llmClient;
    private final LlmProperties llmProperties;
    private final Clock clock;
    private final Duration callerTimeout;

    public ReasonGenerationService(
            LlmClient llmClient,
            LlmProperties llmProperties,
            Clock clock,
            @Value("${app.journey.reason-timeout:PT30S}") Duration callerTimeout) {
        this.llmClient = Objects.requireNonNull(llmClient, "llmClient");
        this.llmProperties = Objects.requireNonNull(llmProperties, "llmProperties");
        this.clock = Objects.requireNonNull(clock, "clock");
        this.callerTimeout = Objects.requireNonNull(callerTimeout, "callerTimeout");
    }

    @Override
    public List<ReasonResultDto> generate(TimelineDto timeline, List<PlaceCandidateDto> candidates) {
        Objects.requireNonNull(timeline, "timeline");
        Objects.requireNonNull(candidates, "candidates");
        List<TimelineSlotDto> slots = timeline.slots();
        if (slots.isEmpty()) {
            log.debug("reason.generate skipped reason=noSlots");
            return List.of();
        }
        long startMillis = clock.millis();
        Outcome outcome = generateSlots(slots, indexByKey(candidates), startMillis);
        log.info("reason.generate slots={} generated={} discarded={} stop={} elapsedMs={}",
                slots.size(), outcome.results().size(), outcome.discarded(), outcome.stop().name(),
                clock.millis() - startMillis);
        if (outcome.stop() != StopReason.NONE && outcome.results().isEmpty()) {
            throw outcome.failure() != null ? outcome.failure() : new BusinessException(ErrorCode.LLM_CALL_FAILED);
        }
        return List.copyOf(outcome.results());
    }

    /** LLM 호출에 쓸 수 있는 시간 = max(호출자 타임아웃 − 안전 여유, 0). */
    Duration budget() {
        Duration budget = callerTimeout.minus(SAFETY_MARGIN);
        return budget.isNegative() ? Duration.ZERO : budget;
    }

    /** 슬롯을 순서대로 1회씩 호출한다. 실패 1회·예산 부족·인터럽트면 남은 슬롯을 부르지 않는다. */
    private Outcome generateSlots(List<TimelineSlotDto> slots, Map<PlaceKey, PlaceCandidateDto> candidateByKey,
            long startMillis) {
        List<ReasonResultDto> results = new ArrayList<>();
        int discarded = 0;
        for (int index = 0; index < slots.size(); index++) {
            if (Thread.currentThread().isInterrupted()) {
                return new Outcome(results, discarded, StopReason.INTERRUPTED, null);
            }
            if (index > 0 && noRoomForNextCall(startMillis)) {
                return new Outcome(results, discarded, StopReason.BUDGET, null);
            }
            TimelineSlotDto slot = slots.get(index);
            String userPrompt = ReasonPrompts.userPrompt(slots, index, candidateByKey.get(PlaceKey.of(slot)));
            String body;
            try {
                body = llmClient.complete(LlmStep.REASON_GENERATION, ReasonPrompts.SYSTEM_PROMPT, userPrompt);
            } catch (BusinessException e) {
                if (e.errorCode() != ErrorCode.LLM_CALL_FAILED) {
                    throw e;
                }
                return new Outcome(results, discarded, StopReason.CALL_FAILED, e);
            }
            ParsedReason parsed = ReasonResponseParser.parse(body, userPrompt);
            if (parsed.accepted()) {
                results.add(new ReasonResultDto(slot.seqNo(), parsed.reason()));
            } else {
                discarded++;
                log.debug("reason.discarded position={} rule={}", index + 1, parsed.discardRule().name());
            }
        }
        return new Outcome(results, discarded, StopReason.NONE, null);
    }

    /** 경과 + 읽기 타임아웃이 예산을 넘으면 새 호출을 시작하지 않는다. */
    private boolean noRoomForNextCall(long startMillis) {
        Duration elapsed = Duration.ofMillis(clock.millis() - startMillis);
        return elapsed.plus(llmProperties.readTimeout()).compareTo(budget()) > 0;
    }

    /** 같은 키 후보가 여러 개면 첫 원소를 쓴다. */
    private static Map<PlaceKey, PlaceCandidateDto> indexByKey(List<PlaceCandidateDto> candidates) {
        Map<PlaceKey, PlaceCandidateDto> byKey = new HashMap<>();
        for (PlaceCandidateDto candidate : candidates) {
            byKey.putIfAbsent(new PlaceKey(candidate.placeType(), candidate.placeRefId()), candidate);
        }
        return byKey;
    }

    /** 슬롯 루프 결과. failure 는 CALL_FAILED 일 때만 있다. */
    private record Outcome(List<ReasonResultDto> results, int discarded, StopReason stop, BusinessException failure) {
    }

    /** 슬롯 루프를 끝낸 사유. 끝까지 돌았으면 NONE. */
    private enum StopReason {
        NONE, CALL_FAILED, BUDGET, INTERRUPTED
    }

    /** 후보 색인 키(슬롯과 후보를 같은 장소로 맞추는 식별자). */
    private record PlaceKey(PlaceType placeType, Long placeRefId) {

        static PlaceKey of(TimelineSlotDto slot) {
            return new PlaceKey(slot.placeType(), slot.placeRefId());
        }
    }
}
