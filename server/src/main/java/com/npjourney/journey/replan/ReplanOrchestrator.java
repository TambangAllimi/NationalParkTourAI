package com.npjourney.journey.replan;

import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.dto.JourneyEditBase;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.journey.dto.ReplanConfirmRequestDto;
import com.npjourney.journey.dto.ReplanProposalResponseDto;
import com.npjourney.journey.dto.ReplanRequestDto;
import com.npjourney.journey.service.JourneyEditService;
import com.npjourney.pipeline.port.ConditionExtraction;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.session.service.SessionConditionService;
import com.npjourney.user.service.UserProfileService;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.time.ZoneId;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;

/**
 * EDT-05·06 의 흐름을 순서대로 부른다: 형식 검증 → 읽기(트랜잭션) → 세션·프로필 → 자유 텍스트 해석(LLM) →
 * 계산(외부 호출) → (확정만) 쓰기(트랜잭션). 이 클래스에는 트랜잭션이 없다.
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class ReplanOrchestrator {

    /** 현재 시각이 일정 날짜와 다를 때. */
    public static final String MSG_OTHER_DATE = "현재 시각이 일정 날짜와 다릅니다.";
    /** 현재 시각이 마지막 완료 항목의 출발 시각보다 이를 때. */
    public static final String MSG_BEFORE_FROZEN = "현재 시각이 완료한 항목의 출발 시각보다 이릅니다.";
    /** 자유 텍스트 해석 결과가 빈 목록일 때. */
    public static final String MSG_NOT_UNDERSTOOD =
            "입력한 내용에서 재계획 사유를 찾지 못했습니다. 사유를 선택하거나 다시 입력해 주세요.";

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");
    private static final long NANOS_PER_MILLI = 1_000_000L;
    private static final String SOURCE_EXPLICIT = "explicit";
    private static final String SOURCE_INTERPRETED = "interpreted";

    private final JourneyEditService journeyEditService;
    private final SessionConditionService sessionConditionService;
    private final UserProfileService userProfileService;
    private final ConditionExtraction conditionExtraction;
    private final CurrentUserProvider currentUserProvider;
    private final ReplanPlanner replanPlanner;

    /** EDT-05: 저장 없이 재계획 결과를 계산한다. */
    public ReplanProposalResponseDto propose(UUID journeyId, ReplanRequestDto request) {
        long startedAt = System.nanoTime();
        ReplanInput input = ReplanRequestValidator.validateShape(request);
        Calculation calculation = calculate(journeyId, input);
        ReplanPlan plan = calculation.plan();
        log.info("journey.replan.proposed journeyId={} codes={} source={} frozen={} items={} llmCalls={} elapsedMs={}",
                journeyId, plan.codes(), calculation.interpreted() ? SOURCE_INTERPRETED : SOURCE_EXPLICIT,
                plan.commit().firstChangedIndex(), plan.afterItems().size(), calculation.interpreted() ? 1 : 0,
                elapsedMsSince(startedAt));
        return new ReplanProposalResponseDto(plan.beforeItems(), plan.afterItems(), plan.beforeTiming(),
                plan.afterTiming(), plan.reasonText(), plan.codes());
    }

    /** EDT-06: 제안과 같은 계산을 한 뒤 남은 구간을 교체해 저장한다. */
    public JourneyResponseDto confirm(UUID journeyId, ReplanConfirmRequestDto request) {
        long startedAt = System.nanoTime();
        ReplanInput input = ReplanRequestValidator.validateShape(request);
        ReplanPlan plan = calculate(journeyId, input).plan();
        JourneyResponseDto response = journeyEditService.commit(journeyId, plan.commit());
        log.info("journey.replan.confirmed journeyId={} codes={} frozen={} items={} targets={} elapsedMs={}",
                journeyId, plan.codes(), plan.commit().firstChangedIndex(), response.items().size(),
                regenerationTargetCountOf(response), elapsedMsSince(startedAt));
        return response;
    }

    /**
     * 제안과 확정이 같은 단계: 읽기 → 현재 시각 검증 → 세션·프로필 → 사유 코드 결정 → 계산.
     * 값싼 검증을 모두 마친 뒤에만 LLM·후보 검색·이동시간을 부른다.
     */
    private Calculation calculate(UUID journeyId, ReplanInput input) {
        JourneyEditBase base = journeyEditService.loadEditable(journeyId);
        OffsetDateTime currentTime = input.currentTime().atZoneSameInstant(SEOUL).toOffsetDateTime();
        validateWindow(base.journey(), currentTime);
        SessionCondition session = findSession(base.sessionId());
        StaminaLevel stamina = userProfileService.get(currentUserProvider.require().userId()).staminaLevel();

        boolean interpreted = input.explicitCodes().isEmpty();
        List<ReplanReason> codes = interpreted ? interpret(input.reasonTextOrNull()) : input.explicitCodes();
        ReplanContext context = new ReplanContext(base, session, stamina, codes, input.reasonTextOrNull(),
                currentTime, input.currentPoint());
        return new Calculation(replanPlanner.plan(context), interpreted);
    }

    /** 일정 날짜(Asia/Seoul)가 같고 마지막 동결 항목의 출발 이후여야 한다. 출발·귀가 정보 없음이 가장 먼저다. */
    private static void validateWindow(JourneyResponseDto journey, OffsetDateTime currentTime) {
        ReplanPlanner.requireReplannable(journey);
        LocalDate scheduleDate = journey.timing().departureTime().atZoneSameInstant(SEOUL).toLocalDate();
        if (!currentTime.toLocalDate().equals(scheduleDate)) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, MSG_OTHER_DATE);
        }
        int frozenCount = ReplanPlanner.frozenCountOf(journey.items());
        if (frozenCount == 0) {
            return;
        }
        JourneyItemResponseDto lastFrozen = journey.items().get(frozenCount - 1);
        if (currentTime.isBefore(lastFrozen.departureTime())) {
            throw new BusinessException(ErrorCode.INVALID_REQUEST, MSG_BEFORE_FROZEN);
        }
    }

    /** 세션이 없는 Journey 는 404 다. 존재(404)·소유(403) 확인은 세션 서비스가 한다. */
    private SessionCondition findSession(String sessionIdOrNull) {
        if (sessionIdOrNull == null) {
            throw new BusinessException(ErrorCode.SESSION_NOT_FOUND);
        }
        return sessionConditionService.getOwnedSession(sessionIdOrNull);
    }

    /**
     * 자유 텍스트를 사유 코드로 해석한다(트랜잭션 밖, 요청당 1회). null 원소·중복·UNAVAILABLE 을 걸러 선언 순서로
     * 돌려주고, 남는 코드가 없으면 400 이다.
     */
    private List<ReplanReason> interpret(String reasonText) {
        List<ReplanReason> raw = conditionExtraction.interpretReplan(reasonText);
        List<ReplanReason> normalized = raw == null ? List.of() : ReplanRequestValidator.normalized(raw);
        List<ReplanReason> usable = normalized.stream().filter(code -> code != ReplanReason.UNAVAILABLE).toList();
        if (!usable.isEmpty()) {
            return usable;
        }
        String message = normalized.isEmpty() ? MSG_NOT_UNDERSTOOD : ReplanRequestValidator.MSG_UNAVAILABLE;
        throw new BusinessException(ErrorCode.INVALID_REQUEST, message);
    }

    /** 확정 직후 PENDING 이면 추천 이유가 아직 없는 항목 수(Step E 대상). */
    private static long regenerationTargetCountOf(JourneyResponseDto response) {
        if (response.reasonStatus() != ReasonStatus.PENDING) {
            return 0;
        }
        return response.items().stream().filter(item -> item.recommendReason() == null).count();
    }

    private static long elapsedMsSince(long startedAtNanos) {
        return (System.nanoTime() - startedAtNanos) / NANOS_PER_MILLI;
    }

    private record Calculation(ReplanPlan plan, boolean interpreted) {
    }
}
