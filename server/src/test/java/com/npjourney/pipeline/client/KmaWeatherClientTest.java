package com.npjourney.pipeline.client;

import static org.assertj.core.api.Assertions.*;
import static org.mockito.ArgumentMatchers.*;
import static org.mockito.Mockito.*;
import com.npjourney.pipeline.dto.WeatherForecastDto.WeatherCondition;
import java.time.*;
import java.util.Map;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.ObjectMapper;

class KmaWeatherClientTest {
    private final ObjectMapper mapper = new ObjectMapper();
    private final ExternalJsonClient http = mock(ExternalJsonClient.class);
    private final Clock clock = Clock.fixed(Instant.parse("2026-10-18T12:10:00Z"), ZoneOffset.UTC);

    @Test void convertsGridAndRejectsInvalidCoordinates() {
        assertThat(KmaGrid.from(37.5665, 126.978)).isEqualTo(new KmaGrid(60, 127));
        assertThatThrownBy(() -> KmaGrid.from(Double.NaN, 126)).isInstanceOf(IllegalArgumentException.class);
        assertThatThrownBy(() -> KmaGrid.from(0, 0)).isInstanceOf(IllegalArgumentException.class);
    }

    @Test void selectsSameFutureSlotAndCachesWithoutReadingDatabase() throws Exception {
        when(http.get(anyString(), anyMap(), anyMap())).thenReturn(mapper.readTree("""
            {"response":{"header":{"resultCode":"00"},"body":{"items":{"item":[
              {"fcstDate":"20261018","fcstTime":"2200","category":"PTY","fcstValue":"2"},
              {"fcstDate":"20261018","fcstTime":"2200","category":"SKY","fcstValue":"4"},
              {"fcstDate":"20261018","fcstTime":"2200","category":"T1H","fcstValue":"19.3"}
            ]}}}}
            """));
        var client = new KmaWeatherClient(http, clock, "dummy-key", true);
        assertThat(client.forecast(35.57, 126.86)).hasValueSatisfying(result -> {
            assertThat(result.condition()).isEqualTo(WeatherCondition.RAIN);
            assertThat(result.temperatureCelsius()).isEqualTo(19);
        });
        client.forecast(35.57, 126.86);
        verify(http, times(1)).get(contains("apis.data.go.kr"), argThat(query ->
                query.get("serviceKey").equals("dummy-key") && query.get("base_time").equals("2030")), eq(Map.of()));
    }

    @Test void staleOrIncompleteForecastIsNotShownAsClearWeather() {
        var stale = mapper.readTree("""
            [{"fcstDate":"20261018","fcstTime":"2000","category":"PTY","fcstValue":"0"},
             {"fcstDate":"20261018","fcstTime":"2000","category":"SKY","fcstValue":"1"}]
            """);
        assertThat(KmaWeatherClient.parse(stale, LocalDateTime.of(2026,10,18,21,10))).isEmpty();
    }

    @Test void upstreamFailureAndMissingKeyReturnEmpty() throws Exception {
        when(http.get(anyString(), anyMap(), anyMap())).thenThrow(new java.io.IOException("test"));
        assertThat(new KmaWeatherClient(http, clock, "dummy", true).forecast(35.57,126.86)).isEmpty();
        reset(http);
        assertThat(new KmaWeatherClient(http, clock, "", true).forecast(35.57,126.86)).isEmpty();
        verifyNoInteractions(http);
    }
}
