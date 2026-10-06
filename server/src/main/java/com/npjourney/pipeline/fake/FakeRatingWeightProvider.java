package com.npjourney.pipeline.fake;

import com.npjourney.common.enums.PlaceType;
import com.npjourney.pipeline.port.RatingWeightProvider;
import java.util.Objects;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** 항상 중립 가중치(1.0)를 돌려주는 Fake. */
@Profile("fake")
@Component
public class FakeRatingWeightProvider implements RatingWeightProvider {

    private static final double NEUTRAL_WEIGHT = 1.0;

    @Override
    public double weightOf(PlaceType placeType, Long placeRefId) {
        Objects.requireNonNull(placeType, "placeType");
        Objects.requireNonNull(placeRefId, "placeRefId");
        return NEUTRAL_WEIGHT;
    }
}
