package com.npjourney.pipeline.rating;

import static com.npjourney.record.repository.RatingFixtures.LOCAL_POI;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.npjourney.TestcontainersConfiguration;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.pipeline.port.RatingWeightProvider;
import com.npjourney.record.repository.RatingFixtures;
import java.time.Clock;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;

/** 실제 DB 평점 → 가중치(AC-RW-W2). 활성 프로필 없음 → !fake 실구현. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({ TestcontainersConfiguration.class, RatingWeightService.class,
		RatingWeightServiceIntegrationTest.ClockConfig.class })
@DisplayName("RatingWeightService 통합 (Testcontainers PostgreSQL)")
class RatingWeightServiceIntegrationTest {

	private static final long VISITED_PLACE = 601L;
	private static final long OTHER_PLACE = 602L;

	@TestConfiguration(proxyBeanMethods = false)
	static class ClockConfig {

		@Bean
		Clock clock() {
			return Clock.systemUTC();
		}
	}

	@Autowired
	RatingWeightProvider provider;

	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void setUp() {
		RatingFixtures fixtures = new RatingFixtures(jdbc);
		fixtures.clear();
		fixtures.visited(1, LOCAL_POI, VISITED_PLACE);
	}

	@Test
	@DisplayName("AC-RW-W2 평점 1점 여행 1건의 방문 장소는 약 0.833, 다른 장소는 1.0")
	void weightsFromRealData() {
		assertThat(provider).isInstanceOf(RatingWeightService.class);
		assertThat(provider.weightOf(PlaceType.LOCAL_POI, VISITED_PLACE)).isCloseTo(0.833, within(1e-3));
		assertThat(provider.weightOf(PlaceType.LOCAL_POI, OTHER_PLACE)).isEqualTo(1.0);
		assertThat(provider.weightOf(PlaceType.PARK_COURSE, VISITED_PLACE)).isEqualTo(1.0);
	}
}
