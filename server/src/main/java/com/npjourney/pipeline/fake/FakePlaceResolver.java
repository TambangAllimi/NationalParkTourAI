package com.npjourney.pipeline.fake;

import com.npjourney.common.enums.PlaceType;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.port.PlaceResolver;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** PlaceResolver 의 Fake 뼈대. 동작은 S5 에서 구현한다. */
@Profile("fake")
@Component
public class FakePlaceResolver implements PlaceResolver {

    @Override
    public PlaceCandidateDto resolve(PlaceType placeType, Long placeRefId) {
        throw new UnsupportedOperationException("S5");
    }
}
