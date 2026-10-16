package com.npjourney.pipeline.engine;

import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.engine.EngineRuleProperties.MealWindow;
import com.npjourney.pipeline.engine.EngineRuleProperties.StaminaLimit;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoField;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;

/**
 * 식사 시간대에 걸린 FOOD 가 없는 창에 쓰지 않은 FOOD 를 기존 방문 사이에 끼워 넣는다.
 * 기존 방문은 제거·교체·재배치·축소하지 않으며, 삽입 결과가 마감과 체력 상한을 그대로 만족할 때만 수용한다.
 */
final class MealPlanner {

    private static final int NO_LEG_LIMIT = Integer.MAX_VALUE;
    private static final int HALF = 2;

    private final TimeslotAssigner assigner;
    private final ConstraintValidator validator;
    private final StayTimePolicy stayTimePolicy;
    private final EngineRuleProperties rules;
    private final JourneySequencer sequencer = new JourneySequencer();

    MealPlanner(TimeslotAssigner assigner, ConstraintValidator validator, StayTimePolicy stayTimePolicy,
            EngineRuleProperties rules) {
        this.assigner = assigner;
        this.validator = validator;
        this.stayTimePolicy = stayTimePolicy;
        this.rules = Objects.requireNonNull(rules, "rules");
    }

    /** 고정 슬롯 없이 식사를 삽입한다. 6인자 오버로드에 빈 목록을 넘기는 것과 같다. */
    FittedPlan insertMeals(PlanInputDto input, List<CategoryRanking> rankings, FittedPlan plan,
            TravelTimeMatrix matrix, StaminaLimit limit) {
        return insertMeals(input, rankings, plan, matrix, limit, List.of());
    }

    /**
     * 창을 시간순으로 한 번씩 처리한다. 방문이 비었거나 FOOD 순위가 없으면 변화 없음.
     * fixedSlots 는 재계획의 동결 구간이다(고정 FOOD 가 창을 덮으면 그 창은 걸린 것으로 본다).
     */
    FittedPlan insertMeals(PlanInputDto input, List<CategoryRanking> rankings, FittedPlan plan,
            TravelTimeMatrix matrix, StaminaLimit limit, List<TimelineSlotDto> fixedSlots) {
        List<PlaceCandidateDto> foodRanked = foodRankedOf(rankings);
        if (plan.visits().isEmpty() || foodRanked.isEmpty()) {
            return plan;
        }
        int minimumFoodStayMin = stayTimePolicy.minimumStayMinOf(PlaceCategory.FOOD);
        FittedPlan current = plan;
        for (MealWindow window : rules.mealWindows()) {
            if (isApplicable(window, input.startTime(), input.endTime(), minimumFoodStayMin)) {
                current = insertFor(input, concretize(input.startTime(), window), foodRanked, current, matrix, limit,
                        fixedSlots);
            }
        }
        return current;
    }

    /** 창 ∩ [startTime, endTime] 의 길이가 FOOD 최소 체류 이상이면 대상이다(끝 시각 오프셋이 달라도 순간 비교). */
    static boolean isApplicable(MealWindow window, OffsetDateTime startTime, OffsetDateTime endTime,
            int minimumFoodStayMin) {
        Window concrete = concretize(startTime, window);
        OffsetDateTime overlapStart = concrete.start().isAfter(startTime) ? concrete.start() : startTime;
        OffsetDateTime overlapEnd = concrete.end().isBefore(endTime) ? concrete.end() : endTime;
        long overlapMin = Math.max(0, ChronoUnit.MINUTES.between(overlapStart, overlapEnd));
        return overlapMin >= minimumFoodStayMin;
    }

    /** startTime 의 로컬 날짜·오프셋 기준 벽시계 [start, end) 를 시각 구간으로 바꾼다(오프셋 유지). */
    private static Window concretize(OffsetDateTime startTime, MealWindow window) {
        OffsetDateTime midnight = startTime.truncatedTo(ChronoUnit.DAYS);
        return new Window(
                midnight.plusMinutes(window.start().get(ChronoField.MINUTE_OF_DAY)),
                midnight.plusMinutes(window.end().get(ChronoField.MINUTE_OF_DAY)));
    }

    private static List<PlaceCandidateDto> foodRankedOf(List<CategoryRanking> rankings) {
        return rankings.stream()
                .filter(ranking -> ranking.category() == PlaceCategory.FOOD)
                .findFirst()
                .map(CategoryRanking::ranked)
                .orElse(List.of());
    }

    private FittedPlan insertFor(PlanInputDto input, Window window, List<PlaceCandidateDto> foodRanked,
            FittedPlan plan, TravelTimeMatrix matrix, StaminaLimit limit, List<TimelineSlotDto> fixedSlots) {
        if (validator.coversMeal(plan.timeline(), window.start(), window.end())
                || fixedFoodCovers(fixedSlots, window)) {
            return plan;
        }
        List<PlaceCandidateDto> unused = foodRanked.stream()
                .filter(candidate -> !plan.visits().contains(candidate))
                .toList();
        if (unused.isEmpty()) {
            return plan;
        }
        Insertion best = null;
        for (int position = 0; position <= plan.visits().size(); position++) {
            Optional<Insertion> trial = insertionAt(input, window, unused, plan, position, matrix, limit);
            if (trial.isPresent() && (best == null || trial.get().distanceMin() < best.distanceMin())) {
                best = trial.get();
            }
        }
        return best == null ? plan : best.plan();
    }

    private static boolean fixedFoodCovers(List<TimelineSlotDto> fixedSlots, Window window) {
        return fixedSlots.stream()
                .filter(slot -> slot.category() == PlaceCategory.FOOD)
                .anyMatch(slot -> ConstraintValidator.overlapsWindow(slot, window.start(), window.end()));
    }

    /** position 번째 방문 앞에 후보 1곳을 넣어 보고, 수용 조건을 만족하면 창 중점과의 거리와 함께 돌려준다. */
    private Optional<Insertion> insertionAt(PlanInputDto input, Window window, List<PlaceCandidateDto> unused,
            FittedPlan plan, int position, TravelTimeMatrix matrix, StaminaLimit limit) {
        boolean first = position == 0;
        PlaceCandidateDto previous = first ? null : plan.visits().get(position - 1);
        Optional<PlaceCandidateDto> candidate = sequencer.nearestWithinCap(
                first ? input.origin() : previous.point(),
                first ? LegLookup.ORIGIN_LABEL : LegLookup.labelOf(previous),
                unused, matrix, first ? NO_LEG_LIMIT : limit.maxLegTravelMin());
        if (candidate.isEmpty()) {
            return Optional.empty();
        }
        FittedPlan trial = withInserted(input, plan, position, candidate.get(), matrix);
        TimelineSlotDto inserted = trial.timeline().slots().get(position);
        if (!ConstraintValidator.overlapsWindow(inserted, window.start(), window.end())
                || !isAcceptable(input, trial.timeline(), limit)) {
            return Optional.empty();
        }
        return Optional.of(new Insertion(trial, distanceFromWindowCenter(inserted, window)));
    }

    private FittedPlan withInserted(PlanInputDto input, FittedPlan plan, int position,
            PlaceCandidateDto candidate, TravelTimeMatrix matrix) {
        List<PlaceCandidateDto> visits = new ArrayList<>(plan.visits());
        List<Integer> stays = new ArrayList<>(plan.stayMinutes());
        visits.add(position, candidate);
        stays.add(position, stayTimePolicy.stayMinOf(candidate));
        return new FittedPlan(visits, stays, assigner.assign(input, visits, stays, matrix));
    }

    /** 마감·연속 이동·총 탐방 상한을 축소·교체 없이 그대로 만족해야 한다. */
    private boolean isAcceptable(PlanInputDto input, TimelineDto timeline, StaminaLimit limit) {
        return validator.meetsReturnDeadline(timeline, input.endTime())
                && validator.meetsLegTravelLimit(timeline, limit.maxLegTravelMin())
                && validator.meetsTourLimit(timeline, limit.maxTourMin());
    }

    /** 슬롯 중점(arrival + stayMin/2)과 창 중점(start + 폭/2)의 차이(분, 절대값). */
    private static long distanceFromWindowCenter(TimelineSlotDto slot, Window window) {
        OffsetDateTime slotCenter = slot.arrival().plusMinutes(slot.stayMin() / HALF);
        long windowWidthMin = ChronoUnit.MINUTES.between(window.start(), window.end());
        OffsetDateTime windowCenter = window.start().plusMinutes(windowWidthMin / HALF);
        return Math.abs(ChronoUnit.MINUTES.between(slotCenter, windowCenter));
    }

    private record Window(OffsetDateTime start, OffsetDateTime end) {
    }

    private record Insertion(FittedPlan plan, long distanceMin) {
    }
}
