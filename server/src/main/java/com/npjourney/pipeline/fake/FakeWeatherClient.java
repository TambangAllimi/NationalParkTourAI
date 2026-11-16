package com.npjourney.pipeline.fake;

import com.npjourney.pipeline.dto.WeatherForecastDto;
import com.npjourney.pipeline.port.WeatherClient;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** 날씨 정보가 없는 상황을 흉내 내는 Fake. 항상 empty. */
@Profile("fake & !live-weather")
@Component
public class FakeWeatherClient implements WeatherClient {

    @Override
    public Optional<WeatherForecastDto> forecast(double lat, double lng) {
        return Optional.empty();
    }
}
