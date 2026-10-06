package com.npjourney.pipeline.fake;

import com.npjourney.pipeline.dto.GeocodeResultDto;
import com.npjourney.pipeline.port.GeocodeClient;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** GeocodeClient 의 Fake 뼈대. 동작은 S5 에서 구현한다. */
@Profile("fake")
@Component
public class FakeGeocodeClient implements GeocodeClient {

    @Override
    public Optional<GeocodeResultDto> geocode(String address) {
        throw new UnsupportedOperationException("S5");
    }
}
