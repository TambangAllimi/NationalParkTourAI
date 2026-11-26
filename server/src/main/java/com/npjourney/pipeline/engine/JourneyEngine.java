package com.npjourney.pipeline.engine;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.RouteResultDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TimelineSlotDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.engine.EngineRuleProperties.StaminaLimit;
import com.npjourney.pipeline.port.RatingWeightProvider;
import java.time.OffsetDateTime;
import java.util.Comparator;
import java.util.List;
import java.util.Objects;

/**
 * Step D 진입점. 후보와 이동시간 행렬로 귀가 마감을 지키는 하루 타임라인을 계산한다(빈으로 등록하지 않음).
 */
public final class JourneyEngine {

    private static final double INVALID_SCORE = 0.0;
    private static final int NO_REMAINING_TOUR_MIN = 0;

    private final RatingWeightProvider ratingWeightProvider;
    private final JourneySequencer sequencer;
    private final StaminaPolicy staminaPolicy;
    private final ConstraintFitter constraintFitter;
    private final MealPlanner mealPlanner;

    /** 기본 규칙({@link EngineRuleProperties#defaults()})으로 위임한다. */
    public JourneyEngine(RatingWeightProvider ratingWeightProvider, StayTimePolicy stayTimePolicy) {
        this(ratingWeightProvider, stayTimePolicy, EngineRuleProperties.defaults());
    }

    public JourneyEngine(RatingWeightProvider ratingWeightProvider, StayTimePolicy stayTimePolicy,
            EngineRuleProperties rules) {
        this.ratingWeightProvider = Objects.requireNonNull(ratingWeightProvider, "ratingWeightProvider");
        Objects.requireNonNull(stayTimePolicy, "stayTimePolicy");
        Objects.requireNonNull(rules, "rules");
        TimeslotAssigner timeslotAssigner = new TimeslotAssigner(stayTimePolicy);
        ConstraintValidator constraintValidator = new ConstraintValidator();
        this.sequencer = new JourneySequencer();
        this.staminaPolicy = new StaminaPolicy(rules);
        this.constraintFitter = new ConstraintFitter(timeslotAssigner, constraintValidator, stayTimePolicy);
        this.mealPlanner = new MealPlanner(timeslotAssigner, constraintValidator, stayTimePolicy, rules);
    }

    /**
     * 점수·순위 → 선택(연속 이동 상한) → 보정(체력·마감) → 식사 삽입 순으로 한 번씩 수행한다.
     * 이후 단계는 1단계에서 만든 rankings 만 읽으므로 weightOf 는 후보당 정확히 1회 호출된다.
     * 시작 시각 이전에 끝난 lockedItems(재계획의 동결 구간)가 있으면 그 구간을 고정한 채 남은 구간만 계획한다.
     */
    public TimelineDto plan(PlanInputDto input, TravelTimeMatrix matrix) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(matrix, "matrix");
        StaminaLimit limit = staminaPolicy.limitOf(input.staminaLevel());
        List<TimelineSlotDto> fixed = fixedSlotsOf(input);
        if (!fixed.isEmpty()) {
            return planAroundFixed(input, matrix, limit, fixed);
        }
        List<CategoryRanking> rankings = sequencer.rank(score(input.candidates()));
        List<RankedVisit> selected =
                sequencer.selectRanked(input.origin(), rankings, matrix, limit.maxLegTravelMin());
        FittedPlan fitted = constraintFitter.fit(input, selected, matrix, limit);
        return mealPlanner.insertMeals(input, rankings, fitted, matrix, limit).timeline();
    }

    /** 출발이 startTime 이하인 lockedItems 만 고정으로 인정하고 seqNo 순으로 돌려준다(입력 목록 순서와 무관). */
    private static List<TimelineSlotDto> fixedSlotsOf(PlanInputDto input) {
        return input.lockedItems().stream()
                .filter(slot -> !slot.departure().isAfter(input.startTime()))
                .sorted(Comparator.comparingInt(TimelineSlotDto::seqNo))
                .toList();
    }

    /**
     * 고정 슬롯과 같은 장소는 점수화 전에 제외하고, 고정 슬롯이 채운 카테고리는 틀에서 건너뛴다.
     * 총 탐방 상한에서는 고정 슬롯의 체류와 고정 슬롯 사이 이동을 뺀다. 결과에는 새 슬롯만 담긴다.
     */
    private TimelineDto planAroundFixed(
            PlanInputDto input, TravelTimeMatrix matrix, StaminaLimit limit, List<TimelineSlotDto> fixed) {
        List<PlaceCandidateDto> pool = input.candidates().stream()
                .filter(candidate -> fixed.stream().noneMatch(slot -> isSamePlace(candidate, slot)))
                .toList();
        List<CategoryRanking> rankings = sequencer.rank(score(pool));
        List<PlaceCategory> coveredCategories = fixed.stream().map(TimelineSlotDto::category).toList();
        List<CategoryRanking> frame = rankings.stream()
                .filter(ranking -> !coveredCategories.contains(ranking.category()))
                .toList();
        StaminaLimit remaining = new StaminaLimit(limit.maxLegTravelMin(),
                Math.max(NO_REMAINING_TOUR_MIN, limit.maxTourMin() - fixedTourMinOf(fixed)));
        List<RankedVisit> selected =
                sequencer.selectRanked(input.origin(), frame, matrix, remaining.maxLegTravelMin());
        FittedPlan fitted = constraintFitter.fit(input, selected, matrix, remaining);
        return mealPlanner.insertMeals(input, rankings, fitted, matrix, remaining, fixed).timeline();
    }

    private static boolean isSamePlace(PlaceCandidateDto candidate, TimelineSlotDto slot) {
        return candidate.placeType() == slot.placeType() && candidate.placeRefId().equals(slot.placeRefId());
    }

    /** 고정 슬롯 체류 합 + 고정 슬롯 사이 이동 합. 마지막 고정 슬롯의 이동은 새 구간과의 연결이라 제외한다. */
    private static int fixedTourMinOf(List<TimelineSlotDto> fixed) {
        int total = 0;
        for (int index = 0; index < fixed.size(); index++) {
            TimelineSlotDto slot = fixed.get(index);
            total += slot.stayMin();
            boolean isLast = index == fixed.size() - 1;
            if (!isLast && slot.travelToNextMin() != null) {
                total += slot.travelToNextMin();
            }
        }
        return total;
    }

    /** 입력 순서대로 후보당 weightOf 를 정확히 1회 호출하고, 가중치는 한 번만 곱한다. */
    private List<ScoredCandidate> score(List<PlaceCandidateDto> candidates) {
        return candidates.stream()
                .map(candidate -> new ScoredCandidate(candidate, sanitize(candidate.score()
                        * ratingWeightProvider.weightOf(candidate.placeType(), candidate.placeRefId()))))
                .toList();
    }

    /** 음수·NaN·무한대는 0.0 으로 정규화한다(가중치 오류로 생성이 실패하거나 정렬이 흔들리지 않게). */
    private static double sanitize(double weightedScore) {
        return Double.isFinite(weightedScore) && weightedScore > INVALID_SCORE ? weightedScore : INVALID_SCORE;
    }

    /**
     * 방문 순서를 입력 그대로 두고 이동시간·체류시간·휴식 간격만으로 도착·출발과 귀가 도착을 배정한다.
     * 순서 결정·교체·제거·식사 삽입·체력 상한을 적용하지 않으며 마감은 판정만 한다(수동 편집 전용 진입점).
     */
    public static final class FixedOrderScheduler {

        private static final int NO_REST_MIN = 0;
        /** TimeslotAssigner 가 읽지 않는 PlanInputDto 필수 값의 자리 채움(교통수단·보행 수준은 시각 배정에 쓰이지 않는다). */
        private static final TransportType UNUSED_TRANSPORT = TransportType.PRIVATE_CAR;
        private static final WalkLevel UNUSED_WALK_LEVEL = WalkLevel.NORMAL;

        private final StayTimePolicy stayTimePolicy;
        private final TimeslotAssigner timeslotAssigner;
        private final ConstraintValidator constraintValidator = new ConstraintValidator();

        public FixedOrderScheduler(StayTimePolicy stayTimePolicy) {
            this.stayTimePolicy = Objects.requireNonNull(stayTimePolicy, "stayTimePolicy");
            this.timeslotAssigner = new TimeslotAssigner(stayTimePolicy);
        }

        /** 방문이 비면 앵커에서 귀가지까지의 구간만 계산한다. 행렬에 필요한 구간이 없으면 IllegalStateException. */
        public Result schedule(Request request, TravelTimeMatrix matrix) {
            Objects.requireNonNull(request, "request");
            Objects.requireNonNull(matrix, "matrix");
            TimelineDto timeline = request.visits().isEmpty()
                    ? directReturn(request, matrix)
                    : assignVisits(request, matrix);
            boolean overDeadline = !constraintValidator.meetsReturnDeadline(timeline, request.endTime());
            return new Result(timeline, overDeadline);
        }

        /** 앵커에서 귀가지로 바로 가는 타임라인. 휴식은 귀가 구간 앞에 들어가지 않는다. */
        private static TimelineDto directReturn(Request request, TravelTimeMatrix matrix) {
            RouteResultDto leg = LegLookup.require(matrix, request.anchorPoint(), request.returnPoint(),
                    LegLookup.ORIGIN_LABEL, LegLookup.RETURN_LABEL);
            return new TimelineDto(request.anchorTime(), null, false, List.of(), leg.durationMin(), leg.estimated(),
                    request.anchorTime().plusMinutes(leg.durationMin()));
        }

        private TimelineDto assignVisits(Request request, TravelTimeMatrix matrix) {
            int restMin = Math.max(NO_REST_MIN, request.restMin());
            OffsetDateTime start = request.anchorIsVisit()
                    ? request.anchorTime().plusMinutes(restMin)
                    : request.anchorTime();
            List<PlaceCandidateDto> places = request.visits().stream().map(Visit::place).toList();
            List<Integer> stays = request.visits().stream().map(this::stayMinOf).toList();
            PlanInputDto input = new PlanInputDto(places, request.anchorPoint(), start, request.endTime(),
                    request.returnPoint(), restMin, UNUSED_TRANSPORT, UNUSED_WALK_LEVEL, null, null, null);
            TimelineDto assigned = timeslotAssigner.assign(input, places, stays, matrix);
            return new TimelineDto(request.anchorTime(), assigned.originTravelMin(), assigned.originTravelEstimated(),
                    assigned.slots(), assigned.returnTravelMin(), assigned.returnTravelEstimated(),
                    assigned.returnArrival());
        }

        private int stayMinOf(Visit visit) {
            Integer explicit = visit.stayMin();
            return explicit != null && explicit >= 0 ? explicit : stayTimePolicy.stayMinOf(visit.place());
        }

        /**
         * 재계산 시작점과 방문 목록.
         *
         * @param anchorPoint 시작 좌표(출발지 또는 마지막으로 보존한 방문의 좌표)
         * @param anchorTime 시작 시각(출발지면 출발 시각, 방문이면 그 방문의 출발 시각)
         * @param anchorIsVisit 앵커가 방문이면 첫 방문 앞에 restMin 이 들어간다
         * @param returnPoint 귀가 좌표
         * @param restMin 인접 방문 사이의 휴식 간격(0 미만은 0)
         * @param endTime 귀가 도착 마감(판정에만 쓴다)
         * @param visits 방문 순서(입력 순서 그대로 배정)
         */
        public record Request(GeoPointDto anchorPoint, OffsetDateTime anchorTime, boolean anchorIsVisit,
                GeoPointDto returnPoint, int restMin, OffsetDateTime endTime, List<Visit> visits) {

            public Request {
                visits = List.copyOf(visits);
            }
        }

        /** 방문 1곳. stayMin 이 null 이거나 음수면 StayTimePolicy 의 체류 시간을 쓴다. */
        public record Visit(PlaceCandidateDto place, Integer stayMin) {
        }

        /** 배정 결과. overDeadline 은 귀가 도착이 마감보다 늦을 때만 true 다(같으면 false). */
        public record Result(TimelineDto timeline, boolean overDeadline) {
        }
    }
}
