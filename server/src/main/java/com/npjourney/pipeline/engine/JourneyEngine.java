package com.npjourney.pipeline.engine;

import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.engine.EngineRuleProperties.StaminaLimit;
import com.npjourney.pipeline.port.RatingWeightProvider;
import java.util.List;
import java.util.Objects;

/**
 * Step D 진입점. 후보와 이동시간 행렬로 귀가 마감을 지키는 하루 타임라인을 계산한다(빈으로 등록하지 않음).
 */
public final class JourneyEngine {

    private static final double INVALID_SCORE = 0.0;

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
     */
    public TimelineDto plan(PlanInputDto input, TravelTimeMatrix matrix) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(matrix, "matrix");
        StaminaLimit limit = staminaPolicy.limitOf(input.staminaLevel());
        List<CategoryRanking> rankings = sequencer.rank(score(input.candidates()));
        List<RankedVisit> selected =
                sequencer.selectRanked(input.origin(), rankings, matrix, limit.maxLegTravelMin());
        FittedPlan fitted = constraintFitter.fit(input, selected, matrix, limit);
        return mealPlanner.insertMeals(input, rankings, fitted, matrix, limit).timeline();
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
}
