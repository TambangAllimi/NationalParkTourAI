package com.npjourney.pipeline.engine;

import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.port.RatingWeightProvider;
import java.util.List;
import java.util.Objects;
import java.util.stream.Stream;

/**
 * Step D 진입점. 후보와 이동시간 행렬로 귀가 마감을 지키는 하루 타임라인을 계산한다(빈으로 등록하지 않음).
 */
public final class JourneyEngine {

    private static final double INVALID_SCORE = 0.0;

    private final RatingWeightProvider ratingWeightProvider;
    private final JourneySequencer sequencer;
    private final TimeslotAssigner timeslotAssigner;
    private final ConstraintValidator constraintValidator;
    private final EngineRuleProperties rules;

    /** 기본 규칙({@link EngineRuleProperties#defaults()})으로 위임한다. */
    public JourneyEngine(RatingWeightProvider ratingWeightProvider, StayTimePolicy stayTimePolicy) {
        this(ratingWeightProvider, stayTimePolicy, EngineRuleProperties.defaults());
    }

    public JourneyEngine(RatingWeightProvider ratingWeightProvider, StayTimePolicy stayTimePolicy,
            EngineRuleProperties rules) {
        this.ratingWeightProvider = Objects.requireNonNull(ratingWeightProvider, "ratingWeightProvider");
        Objects.requireNonNull(stayTimePolicy, "stayTimePolicy");
        this.rules = Objects.requireNonNull(rules, "rules");
        this.sequencer = new JourneySequencer();
        this.timeslotAssigner = new TimeslotAssigner(stayTimePolicy);
        this.constraintValidator = new ConstraintValidator();
    }

    public TimelineDto plan(PlanInputDto input, TravelTimeMatrix matrix) {
        Objects.requireNonNull(input, "input");
        Objects.requireNonNull(matrix, "matrix");
        List<CategoryRanking> rankings = sequencer.rank(score(input.candidates()));
        List<PlaceCandidateDto> visits = sequencer.select(input.origin(), rankings, matrix);
        return fitToReturnDeadline(input, rankings, visits, matrix);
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
     * 마지막 위치부터 현재 방문, 이어서 같은 카테고리의 나머지 후보를 순위 순으로 시도한다.
     * 모두 마감을 넘기면 그 위치를 빼고 앞 위치로 넘어간다. 앞쪽 방문은 바꾸지 않는다.
     */
    private TimelineDto fitToReturnDeadline(PlanInputDto input, List<CategoryRanking> rankings,
            List<PlaceCandidateDto> visits, TravelTimeMatrix matrix) {
        for (int position = visits.size() - 1; position >= 0; position--) {
            List<PlaceCandidateDto> fixed = visits.subList(0, position);
            for (PlaceCandidateDto last : tryOrder(visits.get(position), rankings.get(position).ranked())) {
                TimelineDto timeline = timeslotAssigner.assign(input, append(fixed, last), matrix);
                if (constraintValidator.meetsReturnDeadline(timeline, input.endTime())) {
                    return timeline;
                }
            }
        }
        return timeslotAssigner.assign(input, List.of(), matrix);
    }

    private static List<PlaceCandidateDto> tryOrder(PlaceCandidateDto selected, List<PlaceCandidateDto> ranked) {
        return Stream.concat(Stream.of(selected), ranked.stream().filter(candidate -> !candidate.equals(selected)))
                .toList();
    }

    private static List<PlaceCandidateDto> append(List<PlaceCandidateDto> fixed, PlaceCandidateDto last) {
        return Stream.concat(fixed.stream(), Stream.of(last)).toList();
    }
}
