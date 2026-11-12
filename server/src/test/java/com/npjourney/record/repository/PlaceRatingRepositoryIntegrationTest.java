package com.npjourney.record.repository;

import static com.npjourney.record.repository.RatingFixtures.LOCAL_POI;
import static com.npjourney.record.repository.RatingFixtures.PARK_COURSE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.tuple;

import com.npjourney.TestcontainersConfiguration;
import java.util.UUID;
import java.util.List;
import org.assertj.core.groups.Tuple;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 평점 집계 네이티브 쿼리(AC-RW-Q1~Q5). 실제 PostgreSQL + Flyway 스키마, 테스트마다 롤백. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
@DisplayName("PlaceRatingRepository 집계 (Testcontainers PostgreSQL)")
class PlaceRatingRepositoryIntegrationTest {

	@Autowired
	PlaceRatingRepository repository;

	@Autowired
	JdbcTemplate jdbc;

	private RatingFixtures fixtures;

	@BeforeEach
	void setUp() {
		fixtures = new RatingFixtures(jdbc);
		fixtures.clear();
	}

	/** (place_type, place_ref_id, rating_sum, rating_count) 튜플. */
	private List<Tuple> aggregated() {
		return repository.aggregateVisitedPlaceRatings().stream()
				.map(row -> tuple(row.getPlaceType(), row.getPlaceRefId(), row.getRatingSum(), row.getRatingCount()))
				.toList();
	}

	@Test
	@DisplayName("AC-RW-Q1 평점 있는 여행의 완료 항목만 집계하고 미완료·사진 없는 항목은 뺀다")
	void countsCompletedItemsOnly() {
		UUID journey = fixtures.journey();
		fixtures.story(journey, 4);
		fixtures.item(journey, 1, LOCAL_POI, 101L, true);
		fixtures.item(journey, 2, LOCAL_POI, 102L, false);

		assertThat(aggregated()).containsExactly(tuple(LOCAL_POI, 101L, 4L, 1L));
	}

	@Test
	@DisplayName("AC-RW-Q2 미완료여도 auto·manual 사진이 연결된 항목은 넣고, unmatched 사진만 있으면 뺀다")
	void countsItemsWithMatchedPhotos() {
		UUID journey = fixtures.journey();
		fixtures.story(journey, 2);
		long auto = fixtures.item(journey, 1, LOCAL_POI, 201L, false);
		long manual = fixtures.item(journey, 2, LOCAL_POI, 202L, false);
		long unmatched = fixtures.item(journey, 3, LOCAL_POI, 203L, false);
		fixtures.photo(journey, auto, "auto");
		fixtures.photo(journey, manual, "manual");
		fixtures.photo(journey, unmatched, "unmatched");

		assertThat(aggregated()).containsExactlyInAnyOrder(tuple(LOCAL_POI, 201L, 2L, 1L),
				tuple(LOCAL_POI, 202L, 2L, 1L));
	}

	@Test
	@DisplayName("AC-RW-Q3 rating 이 null 인 여행(과 여행기가 없는 여행)은 집계하지 않는다")
	void excludesUnratedJourneys() {
		UUID unrated = fixtures.journey();
		fixtures.story(unrated, null);
		fixtures.item(unrated, 1, LOCAL_POI, 301L, true);
		UUID noStory = fixtures.journey();
		fixtures.item(noStory, 1, LOCAL_POI, 302L, true);
		fixtures.visited(5, LOCAL_POI, 303L);

		assertThat(aggregated()).containsExactly(tuple(LOCAL_POI, 303L, 5L, 1L));
	}

	@Test
	@DisplayName("AC-RW-Q4 여러 여행의 같은 장소는 sum·count 를 합산한다")
	void sumsAcrossJourneys() {
		fixtures.visited(5, PARK_COURSE, 401L);
		fixtures.visited(1, PARK_COURSE, 401L);
		fixtures.visited(4, PARK_COURSE, 401L);

		assertThat(aggregated()).containsExactly(tuple(PARK_COURSE, 401L, 10L, 3L));
	}

	@Test
	@DisplayName("AC-RW-Q4 같은 여행에 같은 장소가 두 항목(완료·사진 겹침 포함)이어도 그 여행 평점은 1번만 센다")
	void countsJourneyOncePerPlace() {
		UUID journey = fixtures.journey();
		fixtures.story(journey, 3);
		long first = fixtures.item(journey, 1, LOCAL_POI, 402L, true);
		long second = fixtures.item(journey, 2, LOCAL_POI, 402L, false);
		fixtures.photo(journey, first, "auto");
		fixtures.photo(journey, first, "manual");
		fixtures.photo(journey, second, "manual");
		fixtures.visited(5, LOCAL_POI, 402L);

		assertThat(aggregated()).containsExactly(tuple(LOCAL_POI, 402L, 8L, 2L));
	}

	@Test
	@DisplayName("AC-RW-Q5 park_course·local_poi 는 ref id 가 같아도 따로 집계한다")
	void separatesPlaceTypes() {
		UUID journey = fixtures.journey();
		fixtures.story(journey, 5);
		fixtures.item(journey, 1, PARK_COURSE, 501L, true);
		fixtures.item(journey, 2, LOCAL_POI, 501L, true);
		fixtures.visited(1, LOCAL_POI, 501L);

		assertThat(aggregated()).containsExactlyInAnyOrder(tuple(PARK_COURSE, 501L, 5L, 1L),
				tuple(LOCAL_POI, 501L, 6L, 2L));
	}
}
