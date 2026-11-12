package com.npjourney.pipeline.rating;

import com.npjourney.common.enums.PlaceType;
import com.npjourney.pipeline.port.RatingWeightProvider;
import com.npjourney.record.repository.PlaceRatingRepository;
import java.time.Clock;
import java.time.Duration;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * RatingWeightProvider 실구현. 방문이 확인된 장소의 여행기 평점을 한 번에 집계해 캐시하고(10분),
 * 후보마다 DB 를 부르지 않는다. 이력 없음·알 수 없는 장소·집계 실패는 1.0 이며 예외를 던지지 않는다.
 */
@Component
@Profile("!fake")
public class RatingWeightService implements RatingWeightProvider {

    static final Duration CACHE_TTL = Duration.ofMinutes(10);

    private final PlaceRatingRepository repository;
    private final Clock clock;

    public RatingWeightService(PlaceRatingRepository repository, Clock clock) {
        this.repository = repository;
        this.clock = clock;
    }

    @Override
    public double weightOf(PlaceType placeType, Long placeRefId) {
        throw new UnsupportedOperationException("S4 에서 구현");
    }
}
