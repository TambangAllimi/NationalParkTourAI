package com.npjourney.pipeline.fake;

import com.npjourney.pipeline.dto.GeocodeResultDto;
import com.npjourney.pipeline.port.GeocodeClient;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** 지오코딩 결과가 없는 상황을 흉내 내는 Fake. 항상 empty. */
@Profile("fake")
@Component
public class FakeGeocodeClient implements GeocodeClient {

    @Override
    public Optional<GeocodeResultDto> geocode(String address) {
        return Optional.empty();
    }
}
