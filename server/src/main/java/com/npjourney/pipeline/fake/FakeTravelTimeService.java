package com.npjourney.pipeline.fake;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.TransportType;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.port.TravelTimeService;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** TravelTimeService 의 Fake 뼈대. 동작은 S5 에서 구현한다. */
@Profile("fake")
@Component
public class FakeTravelTimeService implements TravelTimeService {

    @Override
    public TravelTimeMatrix buildMatrix(
            GeoPointDto origin, List<PlaceCandidateDto> candidates, TransportType transport) {
        throw new UnsupportedOperationException("S5");
    }
}
