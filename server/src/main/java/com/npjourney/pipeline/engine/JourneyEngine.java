package com.npjourney.pipeline.engine;

import com.npjourney.pipeline.dto.PlanInputDto;
import com.npjourney.pipeline.dto.TimelineDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.port.RatingWeightProvider;
import java.util.Objects;

/**
 * Step D 진입점. 후보와 이동시간 행렬로 귀가 마감을 지키는 하루 타임라인을 계산한다(빈으로 등록하지 않음).
 */
public final class JourneyEngine {

    private final RatingWeightProvider ratingWeightProvider;
    private final JourneySequencer sequencer;
    private final TimeslotAssigner timeslotAssigner;
    private final ConstraintValidator constraintValidator;

    public JourneyEngine(RatingWeightProvider ratingWeightProvider, StayTimePolicy stayTimePolicy) {
        this.ratingWeightProvider = Objects.requireNonNull(ratingWeightProvider, "ratingWeightProvider");
        Objects.requireNonNull(stayTimePolicy, "stayTimePolicy");
        this.sequencer = new JourneySequencer();
        this.timeslotAssigner = new TimeslotAssigner(stayTimePolicy);
        this.constraintValidator = new ConstraintValidator();
    }

    public TimelineDto plan(PlanInputDto input, TravelTimeMatrix matrix) {
        throw new UnsupportedOperationException("S4");
    }
}
