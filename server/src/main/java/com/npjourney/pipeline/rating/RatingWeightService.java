package com.npjourney.pipeline.rating;

import com.npjourney.common.enums.PlaceType;
import com.npjourney.pipeline.port.RatingWeightProvider;
import com.npjourney.record.repository.PlaceRatingRepository;
import com.npjourney.record.repository.PlaceRatingRow;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.Arrays;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * RatingWeightProvider 실구현. 방문이 확인된 장소의 여행기 평점을 한 번에 집계해 캐시하고(10분),
 * 후보마다 DB 를 부르지 않는다. 이력 없음·알 수 없는 장소·집계 실패는 1.0 이며 예외를 던지지 않는다.
 */
@Slf4j
@Component
@Profile("!fake")
public class RatingWeightService implements RatingWeightProvider {

    static final Duration CACHE_TTL = Duration.ofMinutes(10);

    private static final Map<String, PlaceType> PLACE_TYPE_BY_DB_VALUE = Arrays.stream(PlaceType.values())
            .collect(Collectors.toUnmodifiableMap(PlaceType::dbValue, Function.identity()));

    private final PlaceRatingRepository repository;
    private final Clock clock;

    /** 잠금 없이 통째로 교체한다. null 이면 아직 한 번도 읽지 않은 상태다. */
    private volatile Snapshot snapshot;

    public RatingWeightService(PlaceRatingRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    public double weightOf(PlaceType placeType, Long placeRefId) {
        if (placeType == null || placeRefId == null) {
            return RatingWeightPolicy.NEUTRAL_WEIGHT;
        }
        return currentSnapshot().weights()
                .getOrDefault(new PlaceKey(placeType, placeRefId), RatingWeightPolicy.NEUTRAL_WEIGHT);
    }

    private Snapshot currentSnapshot() {
        Instant now = clock.instant();
        Snapshot current = snapshot;
        if (current != null && Duration.between(current.loadedAt(), now).compareTo(CACHE_TTL) < 0) {
            return current;
        }
        Snapshot refreshed = load(current, now);
        snapshot = refreshed;
        return refreshed;
    }

    /** 실패하면 직전 값(처음이면 빈 맵)을 실패 시각으로 다시 기록해, 그때부터 TTL 동안 재시도하지 않는다. */
    private Snapshot load(Snapshot previous, Instant now) {
        try {
            return new Snapshot(toWeights(repository.aggregateVisitedPlaceRatings()), now);
        } catch (RuntimeException e) {
            log.warn("평점 가중치 집계 실패, 직전 값을 유지한다: {}", e.getClass().getName());
            Map<PlaceKey, Double> kept = previous == null ? Map.of() : previous.weights();
            return new Snapshot(kept, now);
        }
    }

    private static Map<PlaceKey, Double> toWeights(List<PlaceRatingRow> rows) {
        Map<PlaceKey, Double> weights = new HashMap<>();
        for (PlaceRatingRow row : rows) {
            PlaceType placeType = toPlaceType(row.getPlaceType());
            if (placeType == null || row.getPlaceRefId() == null) {
                continue;
            }
            double weight = RatingWeightPolicy.weightOf(
                    valueOrZero(row.getRatingSum()), valueOrZero(row.getRatingCount()));
            weights.put(new PlaceKey(placeType, row.getPlaceRefId()), weight);
        }
        return Map.copyOf(weights);
    }

    /** DbValueEnum.dbValue() 기준 역변환. 알 수 없는 값·null 은 null(행 건너뜀). */
    private static PlaceType toPlaceType(String dbValue) {
        return dbValue == null ? null : PLACE_TYPE_BY_DB_VALUE.get(dbValue);
    }

    private static long valueOrZero(Long value) {
        return value == null ? 0L : value;
    }

    private record PlaceKey(PlaceType placeType, Long placeRefId) {
    }

    private record Snapshot(Map<PlaceKey, Double> weights, Instant loadedAt) {
    }
}
