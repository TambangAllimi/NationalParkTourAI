package com.npjourney.pipeline.search;

import static com.npjourney.pipeline.search.SearchFixtures.insertCourse;
import static com.npjourney.pipeline.search.SearchFixtures.insertPoi;
import static com.npjourney.pipeline.search.SearchFixtures.sourceUrlOf;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.TestcontainersConfiguration;
import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.Difficulty;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.PoiCategory;
import com.npjourney.common.enums.RegionName;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.port.PlaceResolver;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

/** DbPlaceResolver 통합 테스트(실제 PostgreSQL + Flyway 스키마, AC-PT-R1~R6). 활성 프로필 없음 → !fake 구현. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, DbPlaceResolver.class})
@DisplayName("DbPlaceResolver 통합 (Testcontainers PostgreSQL)")
class DbPlaceResolverIntegrationTest {

	private static final long MISSING_ID = 987_654_321L;
	private static final long SHARED_ID = 900_001L;
	private static final GeoPointDto COURSE_POINT = new GeoPointDto(35.4880, 126.8860);
	private static final GeoPointDto POI_POINT = new GeoPointDto(35.4892, 126.9027);

	@Autowired
	PlaceResolver placeResolver;

	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void clearTables() {
		SearchFixtures.clearPlacesAndThemes(jdbc);
	}

	private static void assertPlaceNotFound(Runnable call) {
		assertThatThrownBy(call::run)
				.isInstanceOfSatisfying(BusinessException.class, e -> {
					assertThat(e.errorCode()).isEqualTo(ErrorCode.PLACE_NOT_FOUND);
					assertThat(e.errorCode().status()).isEqualTo(HttpStatus.NOT_FOUND);
				});
	}

	@Test
	@DisplayName("AC-PT-R1 존재하는 코스 → 식별자·이름·TRAIL·좌표·출처·난이도·소요시간이 DB 와 같고 score 0.0")
	void resolvesCourse() {
		long id = insertCourse(jdbc, ParkName.NAEJANGSAN, "서래봉코스", Difficulty.HARD, 240,
				COURSE_POINT.lat(), COURSE_POINT.lng(), DataSource.PLAN_A_OFFICIAL);

		PlaceCandidateDto result = placeResolver.resolve(PlaceType.PARK_COURSE, id);

		assertThat(result.placeType()).isEqualTo(PlaceType.PARK_COURSE);
		assertThat(result.placeRefId()).isEqualTo(id);
		assertThat(result.name()).isEqualTo("서래봉코스");
		assertThat(result.category()).isEqualTo(PlaceCategory.TRAIL);
		assertThat(result.point()).isEqualTo(COURSE_POINT);
		assertThat(result.source()).isEqualTo(DataSource.PLAN_A_OFFICIAL);
		assertThat(result.sourceUrl()).isEqualTo(sourceUrlOf("서래봉코스"));
		assertThat(result.difficulty()).isEqualTo(Difficulty.HARD);
		assertThat(result.durationMin()).isEqualTo(240);
		assertThat(result.score()).isZero();
	}

	@Test
	@DisplayName("AC-PT-R2 존재하는 POI → category 는 PlaceCategory.from(poi.category), tags 일치, score 0.0")
	void resolvesPoi() {
		long id = insertPoi(jdbc, RegionName.JEONGEUP, PoiCategory.FOOD, "국화회관", "한식, 가족식당", null,
				POI_POINT.lat(), POI_POINT.lng(), DataSource.PLAN_B_TEAM);

		PlaceCandidateDto result = placeResolver.resolve(PlaceType.LOCAL_POI, id);

		assertThat(result.placeType()).isEqualTo(PlaceType.LOCAL_POI);
		assertThat(result.placeRefId()).isEqualTo(id);
		assertThat(result.name()).isEqualTo("국화회관");
		assertThat(result.category()).isEqualTo(PlaceCategory.from(PoiCategory.FOOD));
		assertThat(result.point()).isEqualTo(POI_POINT);
		assertThat(result.source()).isEqualTo(DataSource.PLAN_B_TEAM);
		assertThat(result.tags()).isEqualTo("한식, 가족식당");
		assertThat(result.score()).isZero();
	}

	@Test
	@DisplayName("AC-PT-R3 없는 코스 id → 404 PLACE_NOT_FOUND")
	void missingCourseIsNotFound() {
		assertPlaceNotFound(() -> placeResolver.resolve(PlaceType.PARK_COURSE, MISSING_ID));
	}

	@Test
	@DisplayName("AC-PT-R3 없는 POI id → 404 PLACE_NOT_FOUND")
	void missingPoiIsNotFound() {
		assertPlaceNotFound(() -> placeResolver.resolve(PlaceType.LOCAL_POI, MISSING_ID));
	}

	@Test
	@DisplayName("AC-PT-R4 좌표(lat·lng)가 없는 코스 → PLACE_NOT_FOUND")
	void courseWithoutCoordinatesIsNotFound() {
		Long id = jdbc.queryForObject("""
				insert into national_park_course (park_name, region, course_name, difficulty, lat, lng, source)
				values (?, ?, ?, ?, null, null, ?)
				returning course_id
				""", Long.class, ParkName.DEOGYUSAN.dbValue(), ParkName.DEOGYUSAN.region().dbValue(), "좌표없는코스",
				Difficulty.NORMAL.dbValue(), DataSource.PLAN_A_OFFICIAL.dbValue());

		assertPlaceNotFound(() -> placeResolver.resolve(PlaceType.PARK_COURSE, id));
	}

	@Test
	@DisplayName("AC-PT-R5 같은 id 라도 placeType 이 다르면 각각 다른 장소를 돌려준다")
	void sameIdDifferentTypeResolvesDifferentPlaces() {
		jdbc.update("""
				insert into national_park_course
				    (course_id, park_name, region, course_name, difficulty, lat, lng, source)
				overriding system value values (?, ?, ?, ?, ?, ?, ?, ?)
				""", SHARED_ID, ParkName.NAEJANGSAN.dbValue(), ParkName.NAEJANGSAN.region().dbValue(), "같은번호코스",
				Difficulty.EASY.dbValue(), COURSE_POINT.lat(), COURSE_POINT.lng(), DataSource.PLAN_A_OFFICIAL.dbValue());
		jdbc.update("""
				insert into local_poi (poi_id, region, category, name, lat, lng, source)
				overriding system value values (?, ?, ?, ?, ?, ?, ?)
				""", SHARED_ID, RegionName.JEONGEUP.dbValue(), PoiCategory.SIGHTSEEING.dbValue(), "같은번호관광지",
				POI_POINT.lat(), POI_POINT.lng(), DataSource.PLAN_B_PUBLIC.dbValue());

		PlaceCandidateDto course = placeResolver.resolve(PlaceType.PARK_COURSE, SHARED_ID);
		PlaceCandidateDto poi = placeResolver.resolve(PlaceType.LOCAL_POI, SHARED_ID);

		assertThat(course.name()).isEqualTo("같은번호코스");
		assertThat(course.category()).isEqualTo(PlaceCategory.TRAIL);
		assertThat(poi.name()).isEqualTo("같은번호관광지");
		assertThat(poi.category()).isEqualTo(PlaceCategory.SIGHTSEEING);
	}

	@Test
	@DisplayName("AC-PT-R6 placeType 이 null 이면 NPE")
	void nullTypeThrowsNpe() {
		assertThatThrownBy(() -> placeResolver.resolve(null, 1L)).isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-PT-R6 placeRefId 가 null 이면 NPE")
	void nullIdThrowsNpe() {
		assertThatThrownBy(() -> placeResolver.resolve(PlaceType.PARK_COURSE, null))
				.isInstanceOf(NullPointerException.class);
	}
}
