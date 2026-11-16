package com.npjourney.pipeline.rating;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.npjourney.common.enums.PlaceType;
import com.npjourney.record.repository.PlaceRatingRepository;
import com.npjourney.record.repository.PlaceRatingRow;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.ZoneOffset;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;

/** 집계 캐시·실패 처리(AC-RW-C1~C6). repository mock + 테스트가 옮기는 Clock. */
@ExtendWith(MockitoExtension.class)
@DisplayName("RatingWeightService 캐시 · 실패 처리")
class RatingWeightServiceTest {

	private static final double TOLERANCE = 1e-9;
	private static final Instant START = Instant.parse("2026-11-12T00:00:00Z");
	private static final Duration TTL = RatingWeightService.CACHE_TTL;

	/** 평점 1점 × 1건 → (1 + 9) / 4 / 3. */
	private static final double ONE_STAR_ONCE = 2.5 / 3.0;
	/** 평점 5점 × 1건 → (5 + 9) / 4 / 3. */
	private static final double FIVE_STARS_ONCE = 3.5 / 3.0;

	@Mock
	private PlaceRatingRepository repository;

	private MovableClock clock;
	private RatingWeightService service;

	@BeforeEach
	void setUp() {
		clock = new MovableClock(START);
		service = new RatingWeightService(repository, clock);
	}

	private record Row(String placeType, Long placeRefId, Long ratingSum, Long ratingCount)
			implements PlaceRatingRow {

		@Override
		public String getPlaceType() {
			return placeType;
		}

		@Override
		public Long getPlaceRefId() {
			return placeRefId;
		}

		@Override
		public Long getRatingSum() {
			return ratingSum;
		}

		@Override
		public Long getRatingCount() {
			return ratingCount;
		}
	}

	private static PlaceRatingRow row(String placeType, long refId, long sum, long count) {
		return new Row(placeType, refId, sum, count);
	}

	/** 테스트가 직접 시각을 옮기는 Clock. */
	private static final class MovableClock extends Clock {

		private Instant now;

		private MovableClock(Instant now) {
			this.now = now;
		}

		void advance(Duration duration) {
			now = now.plus(duration);
		}

		@Override
		public ZoneId getZone() {
			return ZoneOffset.UTC;
		}

		@Override
		public Clock withZone(ZoneId zone) {
			return this;
		}

		@Override
		public Instant instant() {
			return now;
		}
	}

	@Test
	@DisplayName("AC-RW-C1 TTL 안에서 여러 장소를 여러 번 조회해도 집계 쿼리는 1회다")
	void singleQueryWithinTtl() {
		given(repository.aggregateVisitedPlaceRatings())
				.willReturn(List.of(row("local_poi", 1L, 1, 1), row("park_course", 2L, 5, 1)));

		double poi = service.weightOf(PlaceType.LOCAL_POI, 1L);
		double course = service.weightOf(PlaceType.PARK_COURSE, 2L);
		clock.advance(TTL.minusSeconds(1));
		double poiAgain = service.weightOf(PlaceType.LOCAL_POI, 1L);
		double unknown = service.weightOf(PlaceType.LOCAL_POI, 999L);

		assertThat(poi).isCloseTo(ONE_STAR_ONCE, within(TOLERANCE));
		assertThat(course).isCloseTo(FIVE_STARS_ONCE, within(TOLERANCE));
		assertThat(poiAgain).isEqualTo(poi);
		assertThat(unknown).isEqualTo(1.0);
		verify(repository, times(1)).aggregateVisitedPlaceRatings();
	}

	@Test
	@DisplayName("AC-RW-C2 TTL 직전(10분 - 1ms)에는 새로고침하지 않는다")
	void noRefreshJustBeforeTtl() {
		given(repository.aggregateVisitedPlaceRatings()).willReturn(List.of(row("local_poi", 1L, 1, 1)));

		service.weightOf(PlaceType.LOCAL_POI, 1L);
		clock.advance(TTL.minusMillis(1));
		service.weightOf(PlaceType.LOCAL_POI, 1L);

		verify(repository, times(1)).aggregateVisitedPlaceRatings();
	}

	@Test
	@DisplayName("AC-RW-C2 정확히 10분이 지나면(now - loadedAt >= TTL) 다시 읽고 새 값을 반영한다")
	void refreshesAtTtlBoundary() {
		given(repository.aggregateVisitedPlaceRatings()).willReturn(List.of(row("local_poi", 1L, 1, 1)))
				.willReturn(List.of(row("local_poi", 1L, 5, 1)));

		double before = service.weightOf(PlaceType.LOCAL_POI, 1L);
		clock.advance(TTL);
		double after = service.weightOf(PlaceType.LOCAL_POI, 1L);

		assertThat(before).isCloseTo(ONE_STAR_ONCE, within(TOLERANCE));
		assertThat(after).isCloseTo(FIVE_STARS_ONCE, within(TOLERANCE));
		verify(repository, times(2)).aggregateVisitedPlaceRatings();
	}

	@Test
	@DisplayName("AC-RW-C3 스냅샷에 없는 장소는 1.0 이다(같은 ref id 의 다른 타입 포함)")
	void unknownPlaceIsNeutral() {
		given(repository.aggregateVisitedPlaceRatings()).willReturn(List.of(row("local_poi", 1L, 1, 1)));

		assertThat(service.weightOf(PlaceType.LOCAL_POI, 2L)).isEqualTo(1.0);
		assertThat(service.weightOf(PlaceType.PARK_COURSE, 1L)).isEqualTo(1.0);
	}

	@Test
	@DisplayName("AC-RW-C3 placeType·placeRefId 가 null 이면 예외 없이 1.0 이다")
	void nullArgumentsAreNeutral() {
		assertThatCode(() -> {
			assertThat(service.weightOf(null, 1L)).isEqualTo(1.0);
			assertThat(service.weightOf(PlaceType.LOCAL_POI, null)).isEqualTo(1.0);
			assertThat(service.weightOf(null, null)).isEqualTo(1.0);
		}).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("AC-RW-C4 첫 집계가 실패하면 1.0, TTL 안에서는 재시도하지 않고, TTL 뒤 재시도 성공 시 새 값")
	void firstLoadFailureFallsBackThenRetriesAfterTtl() {
		given(repository.aggregateVisitedPlaceRatings())
				.willThrow(new DataAccessResourceFailureException("db down"))
				.willReturn(List.of(row("local_poi", 1L, 1, 1)));

		double failed = service.weightOf(PlaceType.LOCAL_POI, 1L);
		clock.advance(TTL.minusSeconds(1));
		double stillFailed = service.weightOf(PlaceType.LOCAL_POI, 1L);
		verify(repository, times(1)).aggregateVisitedPlaceRatings();

		clock.advance(Duration.ofSeconds(1));
		double recovered = service.weightOf(PlaceType.LOCAL_POI, 1L);

		assertThat(failed).isEqualTo(1.0);
		assertThat(stillFailed).isEqualTo(1.0);
		assertThat(recovered).isCloseTo(ONE_STAR_ONCE, within(TOLERANCE));
		verify(repository, times(2)).aggregateVisitedPlaceRatings();
	}

	@Test
	@DisplayName("AC-RW-C4 집계 예외는 호출자에게 전파되지 않는다")
	void failureDoesNotPropagate() {
		given(repository.aggregateVisitedPlaceRatings()).willThrow(new IllegalStateException("boom"));

		assertThatCode(() -> assertThat(service.weightOf(PlaceType.PARK_COURSE, 7L)).isEqualTo(1.0))
				.doesNotThrowAnyException();
	}

	@Test
	@DisplayName("AC-RW-C5 성공 뒤 다음 새로고침이 실패하면 직전 값을 유지하고 실패 시각부터 TTL 동안 재시도하지 않는다")
	void refreshFailureKeepsPreviousSnapshot() {
		given(repository.aggregateVisitedPlaceRatings()).willReturn(List.of(row("local_poi", 1L, 1, 1)))
				.willThrow(new DataAccessResourceFailureException("db down"));

		double first = service.weightOf(PlaceType.LOCAL_POI, 1L);
		clock.advance(TTL);
		double afterFailure = service.weightOf(PlaceType.LOCAL_POI, 1L);
		clock.advance(TTL.minusSeconds(1));
		double withinRetryWindow = service.weightOf(PlaceType.LOCAL_POI, 1L);

		assertThat(first).isCloseTo(ONE_STAR_ONCE, within(TOLERANCE));
		assertThat(afterFailure).isEqualTo(first);
		assertThat(withinRetryWindow).isEqualTo(first);
		verify(repository, times(2)).aggregateVisitedPlaceRatings();
	}

	@Test
	@DisplayName("AC-RW-C6 알 수 없는 place_type 행은 건너뛰고 나머지 행은 반영한다")
	void skipsUnknownPlaceTypeRows() {
		given(repository.aggregateVisitedPlaceRatings())
				.willReturn(List.of(row("unknown_type", 1L, 1, 1), row("local_poi", 1L, 5, 1)));

		assertThatCode(() -> service.weightOf(PlaceType.LOCAL_POI, 1L)).doesNotThrowAnyException();
		assertThat(service.weightOf(PlaceType.LOCAL_POI, 1L)).isCloseTo(FIVE_STARS_ONCE, within(TOLERANCE));
		assertThat(service.weightOf(PlaceType.PARK_COURSE, 1L)).isEqualTo(1.0);
	}
}
