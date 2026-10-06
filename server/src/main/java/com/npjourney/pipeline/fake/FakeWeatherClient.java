package com.npjourney.pipeline.fake;

import com.npjourney.pipeline.dto.WeatherForecastDto;
import com.npjourney.pipeline.port.WeatherClient;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** WeatherClient 의 Fake 뼈대. 동작은 S5 에서 구현한다. */
@Profile("fake")
@Component
public class FakeWeatherClient implements WeatherClient {

    @Override
    public Optional<WeatherForecastDto> forecast(double lat, double lng) {
        throw new UnsupportedOperationException("S5");
    }
}
