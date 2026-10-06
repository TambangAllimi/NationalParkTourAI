package com.npjourney.pipeline.fake;

import com.npjourney.common.enums.PlaceType;
import com.npjourney.pipeline.port.RatingWeightProvider;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** RatingWeightProvider 의 Fake 뼈대. 동작은 S5 에서 구현한다. */
@Profile("fake")
@Component
public class FakeRatingWeightProvider implements RatingWeightProvider {

    @Override
    public double weightOf(PlaceType placeType, Long placeRefId) {
        throw new UnsupportedOperationException("S5");
    }
}
