package com.npjourney.pipeline.client;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.pipeline.dto.RouteResultDto;
import com.npjourney.pipeline.route.DrivingRoute;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.concurrent.ConcurrentHashMap;
import lombok.extern.slf4j.Slf4j;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import tools.jackson.databind.JsonNode;

/**
 * DrivingRoute 실구현(카카오모빌리티 자동차 길찾기). 일정당 출발지 구간 1회만 부르며, 편집·재계획에서 같은 구간을
 * 반복 호출하지 않도록 30분 캐시한다. 꺼짐·키 없음·실패·경로 없음(result_code≠0)은 예외 없이 empty 이다.
 * 좌표·키·응답 본문은 로그에 남기지 않는다.
 */
@Slf4j
@Component
@Profile("!fake")
public class KakaoDirectionsClient implements DrivingRoute {

    static final String DIRECTIONS_PATH = "/v1/directions";
    static final Duration CACHE_TTL = Duration.ofMinutes(30);
    private static final int CACHE_LIMIT = 256;
    private static final int ROUTE_FOUND = 0;
    private static final double SECONDS_PER_MINUTE = 60.0;
    private static final String AUTH_SCHEME = "KakaoAK ";

    private final ExternalJsonClient http;
    private final Clock clock;
    private final String key;
    private final boolean enabled;
    private final String baseUrl;
    private final Map<Pair, Cached> cache = new ConcurrentHashMap<>();

    private record Pair(GeoPointDto from, GeoPointDto to) {
    }

    private record Cached(Instant expires, Optional<RouteResultDto> result) {
    }

    public KakaoDirectionsClient(ExternalJsonClient http, Clock clock,
            @Value("${app.route.api-key:}") String key,
            @Value("${app.route.enabled:false}") boolean enabled,
            @Value("${app.route.base-url:https://apis-navi.kakaomobility.com}") String baseUrl) {
        this.http = http;
        this.clock = clock;
        this.key = key == null ? "" : key.strip();
        this.enabled = enabled;
        this.baseUrl = baseUrl;
    }

    @Override
    public Optional<RouteResultDto> drive(GeoPointDto from, GeoPointDto to) {
        if (!enabled || key.isEmpty() || from == null || to == null) {
            return Optional.empty();
        }
        Pair pair = new Pair(from, to);
        Instant now = clock.instant();
        Cached hit = cache.get(pair);
        if (hit != null && now.isBefore(hit.expires())) {
            return hit.result();
        }
        Optional<RouteResultDto> result = fetch(from, to);
        if (cache.size() >= CACHE_LIMIT) {
            cache.clear();
        }
        cache.put(pair, new Cached(now.plus(CACHE_TTL), result));
        return result;
    }

    private Optional<RouteResultDto> fetch(GeoPointDto from, GeoPointDto to) {
        try {
            JsonNode route = http.get(baseUrl + DIRECTIONS_PATH,
                    Map.of("origin", lngLat(from), "destination", lngLat(to), "summary", "true"),
                    Map.of("Authorization", AUTH_SCHEME + key)).path("routes").path(0);
            if (route.path("result_code").asInt(-1) != ROUTE_FOUND) {
                return Optional.empty();
            }
            JsonNode summary = route.path("summary");
            int durationMin = (int) Math.ceil(summary.path("duration").asDouble() / SECONDS_PER_MINUTE);
            return Optional.of(new RouteResultDto(durationMin, summary.path("distance").asInt(), false));
        }
        catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return Optional.empty();
        }
        catch (Exception failure) {
            log.warn("route.unavailable cause={}", failure.getClass().getSimpleName());
            return Optional.empty();
        }
    }

    /** 카카오모빌리티 좌표 순서는 "경도,위도"다. */
    private static String lngLat(GeoPointDto point) {
        return point.lng() + "," + point.lat();
    }
}
