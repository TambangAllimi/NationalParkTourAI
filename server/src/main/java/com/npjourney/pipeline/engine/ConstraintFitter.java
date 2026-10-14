package com.npjourney.pipeline.engine;

import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.engine.EngineRuleProperties.StaminaLimit;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.stream.Stream;

/**
 * 체력 상한과 귀가 마감을 만족할 때까지 체류 축소, 후보 교체, 방문 제거 순으로 일정을 보정한다.
 */
final class ConstraintFitter {

    private final TimeslotAssigner assigner;
    private final ConstraintValidator validator;
    private final StayTimePolicy stayTimePolicy;

    ConstraintFitter(TimeslotAssigner assigner, ConstraintValidator validator, StayTimePolicy stayTimePolicy) {
        this.assigner = assigner;
        this.validator = validator;
        this.stayTimePolicy = stayTimePolicy;
    }

    /**
     * 마지막 위치부터 현재 방문, 이어서 같은 카테고리의 나머지 후보를 순위 순으로 시도한다.
     * 모두 실패하면 그 위치를 빼고 앞 위치로 넘어간다. 앞쪽 방문은 후보·순서를 바꾸지 않는다.
     */
    FittedPlan fit(PlanInputDto input, List<RankedVisit> selected, TravelTimeMatrix matrix, StaminaLimit limit) {
        for (int position = selected.size() - 1; position >= 0; position--) {
            List<RankedVisit> fixed = selected.subList(0, position);
            for (RankedVisit trial : tryOrder(selected.get(position))) {
                Optional<FittedPlan> fitted = tryFit(input, append(fixed, trial), matrix, limit);
                if (fitted.isPresent()) {
                    return fitted.get();
                }
            }
        }
        return new FittedPlan(List.of(), List.of(), assigner.assign(input, List.of(), matrix));
    }

    /** 현재 후보를 먼저, 이어서 같은 카테고리의 나머지를 순위 순으로(풀 크기 제한 없음). */
    private static List<RankedVisit> tryOrder(RankedVisit current) {
        return Stream.concat(Stream.of(current.candidate()),
                        current.ranking().ranked().stream().filter(candidate -> !candidate.equals(current.candidate())))
                .map(candidate -> new RankedVisit(current.ranking(), candidate))
                .toList();
    }

    private static List<RankedVisit> append(List<RankedVisit> fixed, RankedVisit last) {
        return Stream.concat(fixed.stream(), Stream.of(last)).toList();
    }

    /**
     * ① 연속 이동 상한 → ② 총 탐방 상한(체류 축소) → ③ 귀가 마감 순으로 검사한다.
     * 마감 초과는 축소로 해결하지 않지만, ② 에서 이미 축소된 결과가 마감을 만족하는 것은 허용한다.
     */
    private Optional<FittedPlan> tryFit(
            PlanInputDto input, List<RankedVisit> trial, TravelTimeMatrix matrix, StaminaLimit limit) {
        List<PlaceCandidateDto> visits = trial.stream().map(RankedVisit::candidate).toList();
        List<Integer> stays = visits.stream().map(stayTimePolicy::stayMinOf).toList();
        TimelineDto timeline = assigner.assign(input, visits, stays, matrix);
        if (!validator.meetsLegTravelLimit(timeline, limit.maxLegTravelMin())) {
            return Optional.empty();
        }
        if (!validator.meetsTourLimit(timeline, limit.maxTourMin())) {
            int excess = validator.tourMinutesOf(timeline) - limit.maxTourMin();
            Optional<List<Integer>> reduced = reduceStays(visits, stays, excess);
            if (reduced.isEmpty()) {
                return Optional.empty();
            }
            stays = reduced.get();
            timeline = assigner.assign(input, visits, stays, matrix);
        }
        if (!validator.meetsReturnDeadline(timeline, input.endTime())) {
            return Optional.empty();
        }
        return Optional.of(new FittedPlan(visits, stays, timeline));
    }

    /**
     * 뒤 방문부터 앞으로, 각 체류를 카테고리 하한까지 필요한 만큼만 줄인다. 이미 하한 이하인 체류는 건드리지 않는다.
     * 하한까지 줄여도 excess 에 못 미치면 빈 값.
     */
    private Optional<List<Integer>> reduceStays(List<PlaceCandidateDto> visits, List<Integer> stays, int excess) {
        List<Integer> reduced = new ArrayList<>(stays);
        int remaining = excess;
        for (int index = visits.size() - 1; index >= 0 && remaining > 0; index--) {
            int stay = stays.get(index);
            int minimum = stayTimePolicy.minimumStayMinOf(visits.get(index).category());
            int cut = Math.min(remaining, Math.max(0, stay - minimum));
            reduced.set(index, stay - cut);
            remaining -= cut;
        }
        return remaining > 0 ? Optional.empty() : Optional.of(List.copyOf(reduced));
    }
}
