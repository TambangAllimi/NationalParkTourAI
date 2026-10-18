package com.npjourney.pipeline.client;

import com.npjourney.pipeline.dto.WeatherForecastDto;
import com.npjourney.pipeline.dto.WeatherForecastDto.WeatherCondition;
import com.npjourney.pipeline.port.WeatherClient;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/** Latest published ultra-short forecast; never reads historical weather_forecast rows. */
@Slf4j
@Component
@Profile("!fake | live-weather")
public class KmaWeatherClient implements WeatherClient {
    private static final ZoneId KST = ZoneId.of("Asia/Seoul");
    private static final DateTimeFormatter DATE = DateTimeFormatter.ofPattern("yyyyMMdd");
    private static final DateTimeFormatter TIME = DateTimeFormatter.ofPattern("HHmm");
    private static final DateTimeFormatter STAMP = DateTimeFormatter.ofPattern("yyyyMMddHHmm");
    private final ExternalJsonClient http;
    private final Clock clock;
    private final String key;
    private final boolean enabled;
    private final Map<KmaGrid, Cached> cache = new ConcurrentHashMap<>();
    private record Cached(Instant expires, Optional<WeatherForecastDto> result) { }

    public KmaWeatherClient(ExternalJsonClient http, Clock clock,
            @Value("${app.weather.api-key:}") String key,
            @Value("${app.weather.enabled:false}") boolean enabled) {
        this.http = http; this.clock = clock; this.key = key; this.enabled = enabled;
    }

    @Override
    public Optional<WeatherForecastDto> forecast(double lat, double lng) {
        if (!enabled || key.isBlank()) return Optional.empty();
        try {
            KmaGrid grid = KmaGrid.from(lat, lng);
            Instant now = clock.instant();
            Cached hit = cache.get(grid);
            if (hit != null && now.isBefore(hit.expires())) return hit.result();
            Optional<WeatherForecastDto> result = fetch(grid);
            if (cache.size() >= 512) cache.clear();
            cache.put(grid, new Cached(now.plus(result.isPresent() ? Duration.ofMinutes(5) : Duration.ofSeconds(30)), result));
            return result;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        } catch (Exception failure) {
            // Exception messages may contain serviceKey URLs: log only the failure class.
            log.warn("weather.unavailable cause={}", failure.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    private Optional<WeatherForecastDto> fetch(KmaGrid grid) throws Exception {
        LocalDateTime now = LocalDateTime.ofInstant(clock.instant(), KST);
        // HH:30 issue is normally available after HH:45; allow 5 more minutes for publication.
        LocalDateTime base = now.minusMinutes(50).withMinute(30).withSecond(0).withNano(0);
        for (int attempt = 0; attempt < 2; attempt++) {
            LocalDateTime issue = base.minusHours(attempt);
            JsonNode response = http.get("https://apis.data.go.kr/1360000/VilageFcstInfoService_2.0/getUltraSrtFcst",
                    Map.of("serviceKey", key, "dataType", "JSON", "pageNo", "1", "numOfRows", "1000",
                            "base_date", issue.format(DATE), "base_time", issue.format(TIME),
                            "nx", Integer.toString(grid.nx()), "ny", Integer.toString(grid.ny())), Map.of());
            String code = response.path("response").path("header").path("resultCode").asText();
            if (!code.equals("00")) {
                if (code.equals("03")) continue;
                return Optional.empty();
            }
            JsonNode items = response.path("response").path("body").path("items").path("item");
            Optional<WeatherForecastDto> forecast = parse(items, now);
            if (forecast.isPresent()) return forecast;
        }
        return Optional.empty();
    }

    static Optional<WeatherForecastDto> parse(JsonNode items, LocalDateTime now) {
        if (!items.isArray()) return Optional.empty();
        TreeMap<LocalDateTime, Map<String, String>> groups = new TreeMap<>();
        for (JsonNode item : items) {
            LocalDateTime valid = LocalDateTime.parse(item.path("fcstDate").asText() + item.path("fcstTime").asText(), STAMP);
            if (valid.isBefore(now) || valid.isAfter(now.plusHours(6))) continue;
            groups.computeIfAbsent(valid, ignored -> new HashMap<>())
                    .put(item.path("category").asText(), item.path("fcstValue").asText());
        }
        for (Map<String, String> group : groups.values()) {
            String pty = group.get("PTY"), sky = group.get("SKY");
            if (pty == null || sky == null) continue;
            WeatherCondition condition = switch (pty) {
                case "3", "7" -> WeatherCondition.SNOW;
                case "1", "2", "4", "5", "6" -> WeatherCondition.RAIN;
                case "0" -> switch (sky) {
                    case "1" -> WeatherCondition.CLEAR;
                    case "3", "4" -> WeatherCondition.CLOUDY;
                    default -> null;
                };
                default -> null;
            };
            if (condition == null) continue;
            Integer temperature = null;
            if (group.containsKey("T1H")) {
                double value = Double.parseDouble(group.get("T1H"));
                if (Double.isFinite(value) && value >= -80 && value <= 60) temperature = (int) Math.round(value);
            }
            return Optional.of(new WeatherForecastDto(condition, temperature));
        }
        return Optional.empty();
    }
}
