package com.npjourney.pipeline.search;

import static com.npjourney.pipeline.contract.PortContractAssertions.assertScoreDescendingWithinCategory;
import static com.npjourney.pipeline.contract.PortContractAssertions.assertStageConsistent;
import static com.npjourney.pipeline.search.SearchFixtures.DEOGYU_ANCHOR;
import static com.npjourney.pipeline.search.SearchFixtures.FAR_COURSE_POINT;
import static com.npjourney.pipeline.search.SearchFixtures.INSIDE;
import static com.npjourney.pipeline.search.SearchFixtures.NAEJANG_ANCHOR;
import static com.npjourney.pipeline.search.SearchFixtures.OUTSIDE;
import static com.npjourney.pipeline.search.SearchFixtures.insertCourse;
import static com.npjourney.pipeline.search.SearchFixtures.insertPoi;
import static com.npjourney.pipeline.search.SearchFixtures.insertSeedPois;
import static com.npjourney.pipeline.search.SearchFixtures.insertTheme;
import static com.npjourney.pipeline.search.SearchFixtures.offset;
import static com.npjourney.pipeline.search.SearchFixtures.session;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.npjourney.TestcontainersConfiguration;
import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.Difficulty;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.PoiCategory;
import com.npjourney.common.enums.RegionName;
import com.npjourney.common.enums.RelaxationStage;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.port.CandidateSearch;
import com.npjourney.session.entity.SessionCondition;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/**
 * CandidateSearchService 통합 테스트(실제 PostgreSQL + Flyway 스키마). 활성 프로필 없음 → !fake 구현이 등록된다.
 * 모든 세션은 tripwire 로 감싸져 있어 user·theme(LAZY) 접근 시 AssertionError 가 난다(AC-F1 통합 경로).
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({TestcontainersConfiguration.class, CandidateSearchService.class})
@DisplayName("CandidateSearchService 통합 (Testcontainers PostgreSQL)")
class CandidateSearchIntegrationTest {

	private static final double SCORE_TOLERANCE = 1e-9;
	private static final double RADIUS = CandidateScorer.RADIUS_DEGREES;

	@Autowired
	CandidateSearch candidateSearch;

	@Autowired
	JdbcTemplate jdbc;

	@BeforeEach
	void clearTables() {
		SearchFixtures.clearPlacesAndThemes(jdbc);
	}

	private CandidateSetDto search(SessionCondition session) {
		CandidateSetDto set = candidateSearch.search(session);
		assertScoreDescendingWithinCategory(set);
		assertStageConsistent(set);
		return set;
	}

	private static List<PlaceCandidateDto> ofCategory(CandidateSetDto set, PlaceCategory category) {
		return set.candidates().stream().filter(c -> c.category() == category).toList();
	}

	private static List<String> names(List<PlaceCandidateDto> candidates) {
		return candidates.stream().map(PlaceCandidateDto::name).toList();
	}

	private long naejangPoi(PoiCategory category, String name, GeoPointDto point, DataSource source) {
		return insertPoi(jdbc, RegionName.JEONGEUP, category, name, null, null, point.lat(), point.lng(), source);
	}

	private long naejangCourse(String name, Difficulty difficulty, Integer durationMin, GeoPointDto point,
			DataSource source) {
		return insertCourse(jdbc, ParkName.NAEJANGSAN, name, difficulty, durationMin, point.lat(), point.lng(),
				source);
	}

	@Nested
	@DisplayName("A. 정상 검색 · 정렬")
	class NormalSearch {

		@Test
		@DisplayName("AC-A1 코스는 출처 순(공단 > 공공 > 팀조사)으로 정렬되고 점수는 3.0, 2.0, 1.0 이다")
		void coursesOrderedBySource() {
			naejangCourse("팀조사코스", Difficulty.EASY, 30, NAEJANG_ANCHOR, DataSource.PLAN_B_TEAM);
			naejangCourse("공공코스", Difficulty.EASY, 60, NAEJANG_ANCHOR, DataSource.PLAN_B_PUBLIC);
			naejangCourse("공단코스", Difficulty.EASY, 240, NAEJANG_ANCHOR, DataSource.PLAN_A_OFFICIAL);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN, WalkLevel.HARD, null, null, null));

			List<PlaceCandidateDto> trails = ofCategory(set, PlaceCategory.TRAIL);
			assertThat(set.stage()).isEqualTo(RelaxationStage.ALL_CONDITIONS);
			assertThat(names(trails)).containsExactly("공단코스", "공공코스", "팀조사코스");
			assertThat(trails).extracting(PlaceCandidateDto::score).containsExactly(3.0, 2.0, 1.0);
		}

		@Test
		@DisplayName("AC-A2 같은 출처 코스는 소요시간 짧은 순이고 null 은 마지막이다")
		void sameSourceCoursesOrderedByDuration() {
			naejangCourse("소요미상", Difficulty.EASY, null, NAEJANG_ANCHOR, DataSource.PLAN_A_OFFICIAL);
			naejangCourse("120분", Difficulty.EASY, 120, NAEJANG_ANCHOR, DataSource.PLAN_A_OFFICIAL);
			naejangCourse("60분", Difficulty.EASY, 60, NAEJANG_ANCHOR, DataSource.PLAN_A_OFFICIAL);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			List<PlaceCandidateDto> trails = ofCategory(set, PlaceCategory.TRAIL);
			assertThat(trails).extracting(PlaceCandidateDto::durationMin).containsExactly(60, 120, null);
			assertThat(trails).extracting(PlaceCandidateDto::score).containsOnly(3.0);
		}

		@Test
		@DisplayName("AC-A3 코스는 COURSE_LIMIT(3)건까지, 소요시간 짧은 3건만 나온다")
		void courseLimit() {
			for (int duration : List.of(50, 10, 40, 20, 30)) {
				naejangCourse("코스" + duration, Difficulty.EASY, duration, NAEJANG_ANCHOR,
						DataSource.PLAN_A_OFFICIAL);
			}

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			List<PlaceCandidateDto> trails = ofCategory(set, PlaceCategory.TRAIL);
			assertThat(trails).hasSize(CandidateSearchService.COURSE_LIMIT);
			assertThat(trails).extracting(PlaceCandidateDto::durationMin).containsExactly(10, 20, 30);
		}

		@Test
		@DisplayName("AC-A4 POI 출처 순위는 거리·태그 가산으로 뒤집히지 않는다(F05)")
		void poiSourceBeatsDistanceAndTags() {
			insertPoi(jdbc, RegionName.JEONGEUP, PoiCategory.FOOD, "팀조사식당", "한식, 카페", null,
					NAEJANG_ANCHOR.lat(), NAEJANG_ANCHOR.lng(), DataSource.PLAN_B_TEAM);
			GeoPointDto edge = offset(NAEJANG_ANCHOR, RADIUS, 0);
			insertPoi(jdbc, RegionName.JEONGEUP, PoiCategory.FOOD, "공공식당", null, null, edge.lat(), edge.lng(),
					DataSource.PLAN_B_PUBLIC);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN, null, null, "한식", "카페"));

			assertThat(names(ofCategory(set, PlaceCategory.FOOD))).containsExactly("공공식당", "팀조사식당");
		}

		@Test
		@DisplayName("AC-A5 같은 출처 POI 는 가까운 순이고 점수는 2.4, 2.1 이다")
		void samesourcePoisOrderedByProximity() {
			naejangPoi(PoiCategory.FOOD, "먼식당", offset(NAEJANG_ANCHOR, 0.036, 0), DataSource.PLAN_B_PUBLIC);
			naejangPoi(PoiCategory.FOOD, "가까운식당", offset(NAEJANG_ANCHOR, 0.009, 0), DataSource.PLAN_B_PUBLIC);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			List<PlaceCandidateDto> foods = ofCategory(set, PlaceCategory.FOOD);
			assertThat(names(foods)).containsExactly("가까운식당", "먼식당");
			assertThat(foods.get(0).score()).isCloseTo(2.4, within(SCORE_TOLERANCE));
			assertThat(foods.get(1).score()).isCloseTo(2.1, within(SCORE_TOLERANCE));
		}

		@Test
		@DisplayName("AC-A6 취향 태그가 일치하는 POI 가 먼저 오고 점수 차는 TAG_MATCH_BONUS(0.2)다")
		void tagMatchBonus() {
			GeoPointDto point = offset(NAEJANG_ANCHOR, 0.01, 0);
			insertPoi(jdbc, RegionName.JEONGEUP, PoiCategory.FOOD, "태그없음", null, null, point.lat(), point.lng(),
					DataSource.PLAN_B_PUBLIC);
			insertPoi(jdbc, RegionName.JEONGEUP, PoiCategory.FOOD, "한식당", "한식, 가족식당", null, point.lat(),
					point.lng(), DataSource.PLAN_B_PUBLIC);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN, null, null, "한식", null));

			List<PlaceCandidateDto> foods = ofCategory(set, PlaceCategory.FOOD);
			assertThat(names(foods)).containsExactly("한식당", "태그없음");
			assertThat(foods.get(0).score() - foods.get(1).score())
					.isCloseTo(CandidateScorer.TAG_MATCH_BONUS, within(SCORE_TOLERANCE));
		}

		@Test
		@DisplayName("AC-A7 취향이 없으면 태그 가산이 없어 점수가 같고 poiId 오름차순이다")
		void noPreferenceMeansNoTagBonus() {
			GeoPointDto point = offset(NAEJANG_ANCHOR, 0.01, 0);
			long first = insertPoi(jdbc, RegionName.JEONGEUP, PoiCategory.FOOD, "태그없음", null, null, point.lat(),
					point.lng(), DataSource.PLAN_B_PUBLIC);
			long second = insertPoi(jdbc, RegionName.JEONGEUP, PoiCategory.FOOD, "한식당", "한식, 가족식당", null,
					point.lat(), point.lng(), DataSource.PLAN_B_PUBLIC);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			List<PlaceCandidateDto> foods = ofCategory(set, PlaceCategory.FOOD);
			assertThat(foods).extracting(PlaceCandidateDto::placeRefId).containsExactly(first, second);
			assertThat(foods.get(0).score()).isEqualTo(foods.get(1).score());
		}

		@Test
		@DisplayName("AC-A8 카테고리당 POI 는 POI_LIMIT_PER_CATEGORY(3)건, 점수 상위만 나온다")
		void poiLimitPerCategory() {
			for (int step : List.of(5, 1, 4, 2, 3)) {
				naejangPoi(PoiCategory.SIGHTSEEING, "관광" + step, offset(NAEJANG_ANCHOR, step * 0.005, 0),
						DataSource.PLAN_B_PUBLIC);
			}

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			List<PlaceCandidateDto> sights = ofCategory(set, PlaceCategory.SIGHTSEEING);
			assertThat(sights).hasSize(CandidateSearchService.POI_LIMIT_PER_CATEGORY);
			assertThat(names(sights)).containsExactly("관광1", "관광2", "관광3");
		}

		@Test
		@DisplayName("AC-A9 숙박(LODGING)은 당일·1박 모두 후보로 나오지 않는다")
		void lodgingExcluded() {
			naejangPoi(PoiCategory.LODGING, "캠핑장", offset(NAEJANG_ANCHOR, INSIDE, 0), DataSource.PLAN_A_OFFICIAL);
			naejangPoi(PoiCategory.FOOD, "식당", offset(NAEJANG_ANCHOR, INSIDE, 0), DataSource.PLAN_B_PUBLIC);

			CandidateSetDto dayTrip = search(session(ParkName.NAEJANGSAN));
			CandidateSetDto oneNight = search(
					session(ParkName.NAEJANGSAN, null, null, null, null, DurationType.ONE_NIGHT));

			for (CandidateSetDto set : List.of(dayTrip, oneNight)) {
				assertThat(set.candidates()).extracting(PlaceCandidateDto::category)
						.doesNotContain(PlaceCategory.LODGING)
						.contains(PlaceCategory.FOOD);
			}
		}

		@Test
		@DisplayName("AC-A10 내장산 세션은 정읍 POI 만 나온다(같은 상자 안 무주 POI 제외)")
		void naejangsanUsesJeongeupRegion() {
			insertPoi(jdbc, RegionName.MUJU, PoiCategory.FOOD, "무주식당", null, null, NAEJANG_ANCHOR.lat(),
					NAEJANG_ANCHOR.lng(), DataSource.PLAN_B_PUBLIC);
			naejangPoi(PoiCategory.FOOD, "정읍식당", NAEJANG_ANCHOR, DataSource.PLAN_B_PUBLIC);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			assertThat(names(set.candidates())).containsExactly("정읍식당");
		}

		@Test
		@DisplayName("AC-A10 덕유산 세션은 무주 POI 만 나온다(같은 상자 안 정읍 POI 제외)")
		void deogyusanUsesMujuRegion() {
			insertPoi(jdbc, RegionName.JEONGEUP, PoiCategory.FOOD, "정읍식당", null, null, DEOGYU_ANCHOR.lat(),
					DEOGYU_ANCHOR.lng(), DataSource.PLAN_B_PUBLIC);
			insertPoi(jdbc, RegionName.MUJU, PoiCategory.FOOD, "무주식당", null, null, DEOGYU_ANCHOR.lat(),
					DEOGYU_ANCHOR.lng(), DataSource.PLAN_B_PUBLIC);

			CandidateSetDto set = search(session(ParkName.DEOGYUSAN));

			assertThat(names(set.candidates())).containsExactly("무주식당");
		}

		@Test
		@DisplayName("AC-A11 내장산 세션에 덕유산 코스는 나오지 않는다")
		void parkFilter() {
			insertCourse(jdbc, ParkName.DEOGYUSAN, "덕유산코스", Difficulty.EASY, 10, DEOGYU_ANCHOR.lat(),
					DEOGYU_ANCHOR.lng(), DataSource.PLAN_A_OFFICIAL);
			naejangCourse("내장산코스", Difficulty.EASY, 60, NAEJANG_ANCHOR, DataSource.PLAN_B_TEAM);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			assertThat(names(ofCategory(set, PlaceCategory.TRAIL))).containsExactly("내장산코스");
		}

		@Test
		@DisplayName("AC-A12 반경 상자 경계(±0.045)는 포함하고 그 밖(0.046)은 제외한다(위도·경도)")
		void boundingBoxBoundary() {
			naejangPoi(PoiCategory.FOOD, "위도경계", new GeoPointDto(NAEJANG_ANCHOR.lat() + RADIUS, NAEJANG_ANCHOR.lng()),
					DataSource.PLAN_B_PUBLIC);
			naejangPoi(PoiCategory.FOOD, "위도밖", new GeoPointDto(NAEJANG_ANCHOR.lat() + 0.046, NAEJANG_ANCHOR.lng()),
					DataSource.PLAN_B_PUBLIC);
			naejangPoi(PoiCategory.SIGHTSEEING, "경도경계",
					new GeoPointDto(NAEJANG_ANCHOR.lat(), NAEJANG_ANCHOR.lng() + RADIUS), DataSource.PLAN_B_PUBLIC);
			naejangPoi(PoiCategory.SIGHTSEEING, "경도밖",
					new GeoPointDto(NAEJANG_ANCHOR.lat(), NAEJANG_ANCHOR.lng() + 0.046), DataSource.PLAN_B_PUBLIC);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			assertThat(names(set.candidates())).containsExactlyInAnyOrder("위도경계", "경도경계");
		}

		@Test
		@DisplayName("AC-A13 코스가 있으면 POI 기준 좌표는 1위 코스 좌표다")
		void anchorIsTopCourse() {
			naejangCourse("먼코스", Difficulty.EASY, 60, FAR_COURSE_POINT, DataSource.PLAN_A_OFFICIAL);
			naejangPoi(PoiCategory.FOOD, "P1", offset(FAR_COURSE_POINT, 0.01, 0), DataSource.PLAN_B_PUBLIC);
			naejangPoi(PoiCategory.FOOD, "P2", offset(NAEJANG_ANCHOR, 0.01, 0), DataSource.PLAN_B_PUBLIC);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			assertThat(names(ofCategory(set, PlaceCategory.FOOD))).containsExactly("P1");
		}

		@Test
		@DisplayName("AC-A13 코스가 2건이면 출처 1위 코스 좌표를 기준으로 한다")
		void anchorIsSourceTopCourseAmongMany() {
			naejangCourse("대표좌표팀조사코스", Difficulty.EASY, 10, NAEJANG_ANCHOR, DataSource.PLAN_B_TEAM);
			naejangCourse("먼공단코스", Difficulty.EASY, 60, FAR_COURSE_POINT, DataSource.PLAN_A_OFFICIAL);
			naejangPoi(PoiCategory.FOOD, "P1", offset(FAR_COURSE_POINT, 0.01, 0), DataSource.PLAN_B_PUBLIC);
			naejangPoi(PoiCategory.FOOD, "P2", offset(NAEJANG_ANCHOR, 0.01, 0), DataSource.PLAN_B_PUBLIC);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			assertThat(names(ofCategory(set, PlaceCategory.TRAIL))).containsExactly("먼공단코스", "대표좌표팀조사코스");
			assertThat(names(ofCategory(set, PlaceCategory.FOOD))).containsExactly("P1");
		}

		@Test
		@DisplayName("AC-A14 코스가 없으면 권역 대표 좌표 상자 안 POI 가 나온다")
		void anchorIsRegionPointWithoutCourse() {
			naejangPoi(PoiCategory.FOOD, "대표좌표근처", offset(NAEJANG_ANCHOR, INSIDE, INSIDE), DataSource.PLAN_B_PUBLIC);
			naejangPoi(PoiCategory.FOOD, "대표좌표밖", offset(NAEJANG_ANCHOR, OUTSIDE, 0), DataSource.PLAN_B_PUBLIC);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			assertThat(set.stage()).isEqualTo(RelaxationStage.ALL_CONDITIONS);
			assertThat(names(set.candidates())).containsExactly("대표좌표근처");
		}

		@Test
		@DisplayName("AC-A15 코스·POI 를 PlaceCandidateDto 로 매핑한다(sourceUrl NULL 은 null, tags 원문)")
		void fieldMapping() {
			long courseId = naejangCourse("단풍길", Difficulty.NORMAL, 90, NAEJANG_ANCHOR, DataSource.PLAN_A_OFFICIAL);
			GeoPointDto poiPoint = offset(NAEJANG_ANCHOR, 0.01, 0.02);
			long poiId = insertPoi(jdbc, RegionName.JEONGEUP, PoiCategory.EXPERIENCE, "체험관", "  한식 , 카페 ", null,
					poiPoint.lat(), poiPoint.lng(), DataSource.PLAN_B_TEAM);
			jdbc.update("update local_poi set source_url = null where poi_id = ?", poiId);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			PlaceCandidateDto course = ofCategory(set, PlaceCategory.TRAIL).get(0);
			assertThat(course.placeType()).isEqualTo(PlaceType.PARK_COURSE);
			assertThat(course.placeRefId()).isEqualTo(courseId);
			assertThat(course.name()).isEqualTo("단풍길");
			assertThat(course.point()).isEqualTo(NAEJANG_ANCHOR);
			assertThat(course.source()).isEqualTo(DataSource.PLAN_A_OFFICIAL);
			assertThat(course.sourceUrl()).isEqualTo(SearchFixtures.sourceUrlOf("단풍길"));
			assertThat(course.difficulty()).isEqualTo(Difficulty.NORMAL);
			assertThat(course.durationMin()).isEqualTo(90);
			assertThat(course.stayMin()).isNull();
			assertThat(course.tags()).isNull();

			PlaceCandidateDto poi = ofCategory(set, PlaceCategory.EXPERIENCE).get(0);
			assertThat(poi.placeType()).isEqualTo(PlaceType.LOCAL_POI);
			assertThat(poi.placeRefId()).isEqualTo(poiId);
			assertThat(poi.name()).isEqualTo("체험관");
			assertThat(poi.point()).isEqualTo(poiPoint);
			assertThat(poi.source()).isEqualTo(DataSource.PLAN_B_TEAM);
			assertThat(poi.sourceUrl()).isNull();
			assertThat(poi.tags()).isEqualTo("  한식 , 카페 ");
			assertThat(poi.difficulty()).isNull();
			assertThat(poi.durationMin()).isNull();
			assertThat(poi.stayMin()).isNull();
		}

		@Test
		@DisplayName("AC-A16 현재 시드(내장산): 내장사(정읍)·내장산 케이블카만 나오고 식음은 0건이다")
		void seedNaejangsan() {
			insertSeedPois(jdbc);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			assertThat(set.stage()).isEqualTo(RelaxationStage.ALL_CONDITIONS);
			assertThat(names(set.candidates())).containsExactly("내장사(정읍)", "내장산 케이블카");
			assertThat(set.candidates()).extracting(PlaceCandidateDto::category)
					.containsExactly(PlaceCategory.SIGHTSEEING, PlaceCategory.EXPERIENCE);
		}

		@Test
		@DisplayName("AC-A16 현재 시드(덕유산): 별미가든·무주덕유산리조트 스키장만 나온다")
		void seedDeogyusan() {
			insertSeedPois(jdbc);

			CandidateSetDto set = search(session(ParkName.DEOGYUSAN));

			assertThat(set.stage()).isEqualTo(RelaxationStage.ALL_CONDITIONS);
			assertThat(names(set.candidates())).containsExactly("별미가든", "무주덕유산리조트 스키장");
			assertThat(set.candidates()).extracting(PlaceCandidateDto::category)
					.containsExactly(PlaceCategory.FOOD, PlaceCategory.EXPERIENCE);
		}

		@Test
		@DisplayName("AC-A17 결과 순서는 TRAIL, FOOD, SIGHTSEEING, EXPERIENCE, COMMERCIAL 이고 식별자 중복이 없다")
		void outputCategoryOrder() {
			givenEveryCategory();

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			assertThat(set.candidates()).extracting(PlaceCandidateDto::category).containsExactly(
					PlaceCategory.TRAIL, PlaceCategory.FOOD, PlaceCategory.SIGHTSEEING, PlaceCategory.EXPERIENCE,
					PlaceCategory.COMMERCIAL);
			assertThat(set.fallbackThemeIds()).isEmpty();
		}
	}

	/** 카테고리 역순으로 넣어 poiId 순서가 출력 순서와 겹치지 않게 한다. */
	private void givenEveryCategory() {
		naejangPoi(PoiCategory.LODGING, "숙소", offset(NAEJANG_ANCHOR, 0.005, 0), DataSource.PLAN_B_PUBLIC);
		naejangPoi(PoiCategory.COMMERCIAL, "시장", offset(NAEJANG_ANCHOR, 0.01, 0), DataSource.PLAN_B_TEAM);
		naejangPoi(PoiCategory.EXPERIENCE, "체험", offset(NAEJANG_ANCHOR, 0, 0.02), DataSource.PLAN_A_OFFICIAL);
		naejangPoi(PoiCategory.SIGHTSEEING, "관광", offset(NAEJANG_ANCHOR, -0.02, 0), DataSource.PLAN_B_PUBLIC);
		insertPoi(jdbc, RegionName.JEONGEUP, PoiCategory.FOOD, "식당", "한식, 카페", null, NAEJANG_ANCHOR.lat(),
				NAEJANG_ANCHOR.lng() - 0.01, DataSource.PLAN_B_TEAM);
		naejangCourse("코스", Difficulty.EASY, 60, NAEJANG_ANCHOR, DataSource.PLAN_A_OFFICIAL);
	}

	@Nested
	@DisplayName("B. 보행량 · 완화")
	class WalkLevelAndRelaxation {

		static Stream<Arguments> walkLevels() {
			return Stream.of(
					Arguments.of(WalkLevel.EASY, List.of(Difficulty.EASY)),
					Arguments.of(WalkLevel.NORMAL, List.of(Difficulty.EASY, Difficulty.NORMAL)),
					Arguments.of(WalkLevel.HARD, Arrays.asList(Difficulty.values())),
					Arguments.of(null, Arrays.asList(Difficulty.values())));
		}

		@ParameterizedTest(name = "AC-B1 maxWalkLevel={0} → {1}")
		@MethodSource("walkLevels")
		@DisplayName("AC-B1 보행 선호 이하 난이도 코스만 1단계에서 나온다")
		void difficultyFilter(WalkLevel walk, List<Difficulty> expected) {
			naejangCourse("쉬움코스", Difficulty.EASY, 10, NAEJANG_ANCHOR, DataSource.PLAN_A_OFFICIAL);
			naejangCourse("보통코스", Difficulty.NORMAL, 20, NAEJANG_ANCHOR, DataSource.PLAN_A_OFFICIAL);
			naejangCourse("어려움코스", Difficulty.HARD, 30, NAEJANG_ANCHOR, DataSource.PLAN_A_OFFICIAL);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN, walk, null, null, null));

			assertThat(set.stage()).isEqualTo(RelaxationStage.ALL_CONDITIONS);
			assertThat(ofCategory(set, PlaceCategory.TRAIL)).extracting(PlaceCandidateDto::difficulty)
					.containsExactlyElementsOf(expected);
		}

		@Test
		@DisplayName("AC-B2 1단계 전체 0건이면 WITHOUT_WALK_LEVEL 로 완화해 어려운 코스와 그 근처 POI 를 낸다")
		void relaxWalkLevel() {
			naejangCourse("어려움코스", Difficulty.HARD, 120, FAR_COURSE_POINT, DataSource.PLAN_A_OFFICIAL);
			naejangPoi(PoiCategory.FOOD, "코스근처식당", offset(FAR_COURSE_POINT, 0.01, 0), DataSource.PLAN_B_PUBLIC);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN, WalkLevel.EASY, null, null, null));

			assertThat(set.stage()).isEqualTo(RelaxationStage.WITHOUT_WALK_LEVEL);
			assertThat(names(set.candidates())).containsExactly("어려움코스", "코스근처식당");
			assertThat(ofCategory(set, PlaceCategory.TRAIL)).extracting(PlaceCandidateDto::difficulty)
					.containsExactly(Difficulty.HARD);
		}

		@Test
		@DisplayName("AC-B3 코스만 0건이면 완화하지 않고 POI 만으로 ALL_CONDITIONS 를 낸다")
		void noRelaxationWhenOnlyCoursesEmpty() {
			naejangCourse("어려움코스", Difficulty.HARD, 120, FAR_COURSE_POINT, DataSource.PLAN_A_OFFICIAL);
			naejangPoi(PoiCategory.FOOD, "대표좌표식당", offset(NAEJANG_ANCHOR, INSIDE, 0), DataSource.PLAN_B_PUBLIC);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN, WalkLevel.EASY, null, null, null));

			assertThat(set.stage()).isEqualTo(RelaxationStage.ALL_CONDITIONS);
			assertThat(names(set.candidates())).containsExactly("대표좌표식당");
			assertThat(ofCategory(set, PlaceCategory.TRAIL)).isEmpty();
		}
	}

	@Nested
	@DisplayName("C. 동반자")
	class Companion {

		@Test
		@DisplayName("AC-C2 동반자 필터는 별칭 일치와 suitable_for NULL 을 통과시킨다")
		void companionFilter() {
			GeoPointDto point = offset(NAEJANG_ANCHOR, INSIDE, 0);
			insertPoi(jdbc, RegionName.JEONGEUP, PoiCategory.FOOD, "고령자식당", null, "고령자, 유아", point.lat(),
					point.lng(), DataSource.PLAN_B_PUBLIC);
			insertPoi(jdbc, RegionName.JEONGEUP, PoiCategory.FOOD, "단체식당", null, "단체", point.lat(), point.lng(),
					DataSource.PLAN_B_PUBLIC);
			insertPoi(jdbc, RegionName.JEONGEUP, PoiCategory.FOOD, "정보없음식당", null, null, point.lat(), point.lng(),
					DataSource.PLAN_B_PUBLIC);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN, null, "부모님", null, null));

			assertThat(set.stage()).isEqualTo(RelaxationStage.ALL_CONDITIONS);
			assertThat(names(set.candidates())).containsExactly("고령자식당", "정보없음식당");
		}

		@Test
		@DisplayName("AC-C3 동반자에 맞는 POI 가 없으면 WITHOUT_COMPANION 으로 완화한다")
		void relaxCompanion() {
			GeoPointDto point = offset(NAEJANG_ANCHOR, INSIDE, 0);
			insertPoi(jdbc, RegionName.JEONGEUP, PoiCategory.FOOD, "단체식당", null, "단체", point.lat(), point.lng(),
					DataSource.PLAN_B_PUBLIC);
			insertPoi(jdbc, RegionName.JEONGEUP, PoiCategory.SIGHTSEEING, "단체관광", null, "단체", point.lat(),
					point.lng(), DataSource.PLAN_B_PUBLIC);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN, null, "커플", null, null));

			assertThat(set.stage()).isEqualTo(RelaxationStage.WITHOUT_COMPANION);
			assertThat(names(set.candidates())).containsExactly("단체식당", "단체관광");
		}

		@Test
		@DisplayName("AC-C4 동반자 조건은 코스에 적용되지 않는다")
		void companionNotAppliedToCourses() {
			naejangCourse("쉬운코스", Difficulty.EASY, 60, NAEJANG_ANCHOR, DataSource.PLAN_A_OFFICIAL);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN, null, "커플", null, null));

			assertThat(set.stage()).isEqualTo(RelaxationStage.ALL_CONDITIONS);
			assertThat(names(set.candidates())).containsExactly("쉬운코스");
		}

		@Test
		@DisplayName("AC-C5 동반자가 없으면 suitable_for 가 있는 POI 도 1단계에서 나온다")
		void noCompanionNoFilter() {
			GeoPointDto point = offset(NAEJANG_ANCHOR, INSIDE, 0);
			insertPoi(jdbc, RegionName.JEONGEUP, PoiCategory.FOOD, "단체식당", null, "단체", point.lat(), point.lng(),
					DataSource.PLAN_B_PUBLIC);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			assertThat(set.stage()).isEqualTo(RelaxationStage.ALL_CONDITIONS);
			assertThat(names(set.candidates())).containsExactly("단체식당");
		}
	}

	@Nested
	@DisplayName("D. 테마 폴백")
	class ThemeFallback {

		@Test
		@DisplayName("AC-D1 region 이 null 이면 전체 테마 ID 를 sort_order 순으로 돌려준다")
		void regionNullFallback() {
			long naejang = insertTheme(jdbc, "내장산테마", ParkName.NAEJANGSAN, 2);
			long deogyu = insertTheme(jdbc, "덕유산테마", ParkName.DEOGYUSAN, 1);
			long common = insertTheme(jdbc, "공통테마", null, 0);

			CandidateSetDto set = search(session(null));

			assertThat(set.candidates()).isEmpty();
			assertThat(set.stage()).isEqualTo(RelaxationStage.THEME_FALLBACK);
			assertThat(set.fallbackThemeIds()).containsExactly(common, deogyu, naejang);
		}

		@Test
		@DisplayName("AC-D2 전 단계 0건이면 해당 권역과 공통 테마 ID 를 sort_order 순으로 돌려준다")
		void allStagesEmptyFallback() {
			long naejang = insertTheme(jdbc, "내장산테마", ParkName.NAEJANGSAN, 2);
			insertTheme(jdbc, "덕유산테마", ParkName.DEOGYUSAN, 1);
			long common = insertTheme(jdbc, "공통테마", null, 0);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN, WalkLevel.EASY, "커플", "한식", null));

			assertThat(set.stage()).isEqualTo(RelaxationStage.THEME_FALLBACK);
			assertThat(set.candidates()).isEmpty();
			assertThat(set.fallbackThemeIds()).containsExactly(common, naejang);
		}

		@Test
		@DisplayName("AC-D3 테마도 없으면 빈 ID 목록으로 THEME_FALLBACK 을 돌려준다")
		void noThemes() {
			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			assertThat(set.stage()).isEqualTo(RelaxationStage.THEME_FALLBACK);
			assertThat(set.candidates()).isEmpty();
			assertThat(set.fallbackThemeIds()).isEmpty();
		}
	}

	@Nested
	@DisplayName("F. 계약 · 결정론")
	class ContractAndDeterminism {

		@Test
		@DisplayName("AC-F2 같은 세션으로 두 번 검색하면 결과가 같다")
		void deterministic() {
			givenEveryCategory();

			CandidateSetDto first = search(session(ParkName.NAEJANGSAN, null, null, "한식", "카페"));
			CandidateSetDto second = search(session(ParkName.NAEJANGSAN, null, null, "한식", "카페"));

			assertThat(second).isEqualTo(first);
		}

		@Test
		@DisplayName("AC-F3 모든 점수는 유한하고 1.0 이상이며, POI 는 출처 점수 + 1.0 미만이다")
		void scoreRange() {
			givenEveryCategory();

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN, null, null, "한식", "카페"));

			assertThat(set.candidates()).isNotEmpty().allSatisfy(candidate -> {
				assertThat(candidate.score()).isFinite().isGreaterThanOrEqualTo(1.0);
				if (candidate.placeType() == PlaceType.LOCAL_POI) {
					double sourceScore = DataSource.values().length - candidate.source().priority();
					assertThat(candidate.score()).isLessThan(sourceScore + 1.0);
				}
			});
		}
	}

	@Nested
	@DisplayName("F4. 트랜잭션 밖 호출")
	class OutsideTransaction {

		@AfterEach
		void deleteCommittedThemes() {
			SearchFixtures.clearPlacesAndThemes(jdbc);
		}

		@Test
		@Transactional(propagation = Propagation.NOT_SUPPORTED)
		@DisplayName("AC-F4 테스트 트랜잭션 없이도 region=null 검색이 테마 ID 를 돌려준다")
		void callableWithoutOuterTransaction() {
			long theme = insertTheme(jdbc, "공통테마", null, 0);

			CandidateSetDto set = search(session(null));

			assertThat(set.stage()).isEqualTo(RelaxationStage.THEME_FALLBACK);
			assertThat(set.fallbackThemeIds()).containsExactly(theme);
		}
	}
}
