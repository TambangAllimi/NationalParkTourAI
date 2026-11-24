package com.npjourney.pipeline.search;

import static com.npjourney.pipeline.contract.PortContractAssertions.assertScoreDescendingWithinCategory;
import static com.npjourney.pipeline.contract.PortContractAssertions.assertStageConsistent;
import static com.npjourney.pipeline.search.SearchFixtures.NAEJANG_ANCHOR;
import static com.npjourney.pipeline.search.SearchFixtures.session;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.assertj.core.api.Assertions.within;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyCollection;
import static org.mockito.ArgumentMatchers.anyDouble;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import ch.qos.logback.classic.Level;
import ch.qos.logback.classic.spi.ILoggingEvent;
import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.embeddable.SourceInfo;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.Difficulty;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PoiCategory;
import com.npjourney.common.enums.RegionName;
import com.npjourney.common.enums.RelaxationStage;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.pipeline.dto.CandidateSetDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.orchestration.LogCapture;
import com.npjourney.place.entity.LocalPoi;
import com.npjourney.place.entity.NationalParkCourse;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.theme.entity.ThemeCard;
import com.npjourney.theme.repository.ThemeCardRepository;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.Set;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;
import org.springframework.dao.DataAccessResourceFailureException;

/** CandidateSearchService 단위 테스트(Spring 없음, 저장소 mock). 세션은 모두 tripwire 로 감싼다. */
@DisplayName("CandidateSearchService 단위 (Mockito)")
class CandidateSearchServiceTest {

	private static final Set<Difficulty> ALL_DIFFICULTIES = Set.of(Difficulty.values());

	private CourseCandidateRepository courseRepository;
	private PoiCandidateRepository poiRepository;
	private ThemeCardRepository themeCardRepository;
	private CandidateSearchService service;

	@BeforeEach
	void setUp() {
		courseRepository = mock(CourseCandidateRepository.class);
		poiRepository = mock(PoiCandidateRepository.class);
		themeCardRepository = mock(ThemeCardRepository.class);
		service = new CandidateSearchService(courseRepository, poiRepository, themeCardRepository);
	}

	private CandidateSetDto search(SessionCondition session) {
		CandidateSetDto set = service.search(session);
		assertScoreDescendingWithinCategory(set);
		assertStageConsistent(set);
		return set;
	}

	private static NationalParkCourse course(long id, Difficulty difficulty) {
		NationalParkCourse course = mock(NationalParkCourse.class);
		given(course.getCourseId()).willReturn(id);
		given(course.getParkName()).willReturn(ParkName.NAEJANGSAN);
		given(course.getRegion()).willReturn(RegionName.JEONGEUP);
		given(course.getCourseName()).willReturn("코스" + id);
		given(course.getDifficulty()).willReturn(difficulty);
		given(course.getDurationMin()).willReturn(60);
		given(course.getPoint()).willReturn(new GeoPoint(NAEJANG_ANCHOR.lat(), NAEJANG_ANCHOR.lng()));
		given(course.getSourceInfo()).willReturn(new SourceInfo(DataSource.PLAN_A_OFFICIAL, null));
		return course;
	}

	private static LocalPoi poi(long id, String suitableFor) {
		LocalPoi poi = mock(LocalPoi.class);
		given(poi.getPoiId()).willReturn(id);
		given(poi.getRegion()).willReturn(RegionName.JEONGEUP);
		given(poi.getCategory()).willReturn(PoiCategory.FOOD);
		given(poi.getName()).willReturn("식당" + id);
		given(poi.getTags()).willReturn("한식");
		given(poi.getSuitableFor()).willReturn(suitableFor);
		given(poi.getPoint()).willReturn(new GeoPoint(NAEJANG_ANCHOR.lat() + 0.01, NAEJANG_ANCHOR.lng()));
		given(poi.getSourceInfo()).willReturn(new SourceInfo(DataSource.PLAN_B_PUBLIC, null));
		return poi;
	}

	private static ThemeCard theme(long id) {
		ThemeCard theme = mock(ThemeCard.class);
		given(theme.getThemeId()).willReturn(id);
		return theme;
	}

	private static Collection<Difficulty> difficultiesExactly(Set<Difficulty> expected) {
		return argThat(actual -> actual != null && actual.size() == expected.size() && Set.copyOf(actual).equals(expected));
	}

	@Nested
	@DisplayName("B. 단계 진행")
	class Stages {

		@Test
		@DisplayName("AC-B4 모두 0건이면 [EASY]·전체·전체 난이도로 3단계 검색 후 권역 테마를 1회 조회한다")
		void runsThreeStagesThenThemes() {
			CandidateSetDto set = search(session(ParkName.NAEJANGSAN, WalkLevel.EASY, "커플", null, null));

			InOrder order = inOrder(courseRepository, poiRepository, themeCardRepository);
			order.verify(courseRepository).findCandidates(eq(ParkName.NAEJANGSAN),
					difficultiesExactly(Set.of(Difficulty.EASY)));
			order.verify(poiRepository).findInBoundingBox(eq(RegionName.JEONGEUP), anyCollection(), anyDouble(),
					anyDouble(), anyDouble(), anyDouble());
			order.verify(courseRepository).findCandidates(eq(ParkName.NAEJANGSAN),
					difficultiesExactly(ALL_DIFFICULTIES));
			order.verify(poiRepository).findInBoundingBox(eq(RegionName.JEONGEUP), anyCollection(), anyDouble(),
					anyDouble(), anyDouble(), anyDouble());
			order.verify(courseRepository).findCandidates(eq(ParkName.NAEJANGSAN),
					difficultiesExactly(ALL_DIFFICULTIES));
			order.verify(poiRepository).findInBoundingBox(eq(RegionName.JEONGEUP), anyCollection(), anyDouble(),
					anyDouble(), anyDouble(), anyDouble());
			order.verify(themeCardRepository).findByRegionOrRegionIsNullOrderBySortOrderAsc(ParkName.NAEJANGSAN);
			verify(courseRepository, times(3)).findCandidates(any(), any());
			verify(poiRepository, times(3)).findInBoundingBox(any(), any(), anyDouble(), anyDouble(), anyDouble(),
					anyDouble());
			verify(themeCardRepository, never()).findAllByOrderBySortOrderAsc();
			assertThat(set.stage()).isEqualTo(RelaxationStage.THEME_FALLBACK);
		}

		@Test
		@DisplayName("AC-B4 POI 조회 카테고리는 LODGING 을 뺀 POI_CATEGORIES 다")
		void poiCategoriesExcludeLodging() {
			search(session(ParkName.NAEJANGSAN));

			verify(poiRepository, times(3)).findInBoundingBox(eq(RegionName.JEONGEUP),
					argThat(categories -> categories != null
							&& Set.copyOf(categories).equals(Set.copyOf(CandidateSearchService.POI_CATEGORIES))),
					anyDouble(), anyDouble(), anyDouble(), anyDouble());
		}

		@Test
		@DisplayName("AC-B5 1단계에서 후보가 나오면 멈춘다(코스·POI 각 1회, 테마 0회)")
		void stopsAtFirstNonEmptyStage() {
			NationalParkCourse course = course(1L, Difficulty.EASY);
			given(courseRepository.findCandidates(any(), any())).willReturn(List.of(course));

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN, WalkLevel.EASY, null, null, null));

			assertThat(set.stage()).isEqualTo(RelaxationStage.ALL_CONDITIONS);
			verify(courseRepository, times(1)).findCandidates(any(), any());
			verify(poiRepository, times(1)).findInBoundingBox(any(), any(), anyDouble(), anyDouble(), anyDouble(),
					anyDouble());
			verifyNoInteractions(themeCardRepository);
		}
	}

	@Nested
	@DisplayName("D. 테마 폴백")
	class Fallback {

		@Test
		@DisplayName("AC-D1 region 이 null 이면 코스·POI 를 조회하지 않고 전체 테마를 1회 조회한다")
		void regionNullSkipsPlaceQueries() {
			ThemeCard first = theme(30L);
			ThemeCard second = theme(10L);
			given(themeCardRepository.findAllByOrderBySortOrderAsc()).willReturn(List.of(first, second));

			CandidateSetDto set = search(session(null));

			assertThat(set.stage()).isEqualTo(RelaxationStage.THEME_FALLBACK);
			assertThat(set.candidates()).isEmpty();
			assertThat(set.fallbackThemeIds()).containsExactly(30L, 10L);
			verifyNoInteractions(courseRepository, poiRepository);
			verify(themeCardRepository, times(1)).findAllByOrderBySortOrderAsc();
			verify(themeCardRepository, never()).findByRegionOrRegionIsNullOrderBySortOrderAsc(any());
		}

		@Test
		@DisplayName("AC-D4 POI 후보가 나오면 테마 저장소를 전혀 호출하지 않는다")
		void noThemeQueryWhenCandidatesFound() {
			LocalPoi found = poi(5L, null);
			given(poiRepository.findInBoundingBox(any(), any(), anyDouble(), anyDouble(), anyDouble(), anyDouble()))
					.willReturn(List.of(found));

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			assertThat(set.candidates()).hasSize(1);
			verifyNoInteractions(themeCardRepository);
		}
	}

	@Nested
	@DisplayName("E. 오류 전파")
	class Errors {

		@Test
		@DisplayName("AC-E1 코스 쿼리 예외는 같은 인스턴스로 전파되고 POI·테마는 조회하지 않는다")
		void courseQueryErrorPropagates() {
			DataAccessResourceFailureException failure = new DataAccessResourceFailureException("db down");
			given(courseRepository.findCandidates(any(), any())).willThrow(failure);

			assertThatThrownBy(() -> service.search(session(ParkName.NAEJANGSAN))).isSameAs(failure);
			verifyNoInteractions(poiRepository, themeCardRepository);
		}

		@Test
		@DisplayName("AC-E2 POI 쿼리 예외는 그대로 전파되고 테마는 조회하지 않는다")
		void poiQueryErrorPropagates() {
			DataAccessResourceFailureException failure = new DataAccessResourceFailureException("db down");
			given(poiRepository.findInBoundingBox(any(), any(), anyDouble(), anyDouble(), anyDouble(), anyDouble()))
					.willThrow(failure);

			assertThatThrownBy(() -> service.search(session(ParkName.NAEJANGSAN))).isSameAs(failure);
			verifyNoInteractions(themeCardRepository);
		}

		@Test
		@DisplayName("AC-E3 테마 쿼리 예외는 빈 폴백으로 바뀌지 않고 그대로 전파된다")
		void themeQueryErrorPropagates() {
			DataAccessResourceFailureException failure = new DataAccessResourceFailureException("db down");
			given(themeCardRepository.findByRegionOrRegionIsNullOrderBySortOrderAsc(any())).willThrow(failure);

			assertThatThrownBy(() -> service.search(session(ParkName.NAEJANGSAN))).isSameAs(failure);
		}

		@Test
		@DisplayName("AC-E4 search(null) 은 NullPointerException 이고 저장소를 호출하지 않는다")
		void nullConditionRejected() {
			assertThatThrownBy(() -> service.search(null)).isInstanceOf(NullPointerException.class);
			verifyNoInteractions(courseRepository, poiRepository, themeCardRepository);
		}
	}

	@Nested
	@DisplayName("F1. LAZY 미접근(tripwire 5경로)")
	class LazyTripwire {

		@Test
		@DisplayName("AC-F1(a) 정상 경로에서 user·theme 를 읽지 않는다")
		void normalPath() {
			NationalParkCourse easy = course(1L, Difficulty.EASY);
			given(courseRepository.findCandidates(any(), any())).willReturn(List.of(easy));

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN, WalkLevel.EASY, "부모님", "한식", "사진 위주"));

			assertThat(set.stage()).isEqualTo(RelaxationStage.ALL_CONDITIONS);
		}

		@Test
		@DisplayName("AC-F1(b) WITHOUT_WALK_LEVEL 경로에서 user·theme 를 읽지 않는다")
		void withoutWalkLevelPath() {
			NationalParkCourse hard = course(2L, Difficulty.HARD);
			given(courseRepository.findCandidates(any(), any())).willReturn(List.of(), List.of(hard));

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN, WalkLevel.EASY, null, null, null));

			assertThat(set.stage()).isEqualTo(RelaxationStage.WITHOUT_WALK_LEVEL);
		}

		@Test
		@DisplayName("AC-F1(c) WITHOUT_COMPANION 경로에서 user·theme 를 읽지 않는다")
		void withoutCompanionPath() {
			LocalPoi groupOnly = poi(3L, "단체");
			given(poiRepository.findInBoundingBox(any(), any(), anyDouble(), anyDouble(), anyDouble(), anyDouble()))
					.willReturn(List.of(groupOnly));

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN, null, "커플", null, null));

			assertThat(set.stage()).isEqualTo(RelaxationStage.WITHOUT_COMPANION);
		}

		@Test
		@DisplayName("AC-F1(d) 전 단계 0건 경로에서 user·theme 를 읽지 않는다")
		void allEmptyPath() {
			CandidateSetDto set = search(session(ParkName.DEOGYUSAN, WalkLevel.NORMAL, "커플", null, null));

			assertThat(set.stage()).isEqualTo(RelaxationStage.THEME_FALLBACK);
		}

		@Test
		@DisplayName("AC-F1(e) region=null 경로에서 user·theme 를 읽지 않는다")
		void regionNullPath() {
			CandidateSetDto set = search(session(null));

			assertThat(set.stage()).isEqualTo(RelaxationStage.THEME_FALLBACK);
		}
	}

	@Nested
	@DisplayName("L. 로그")
	class Logging {

		private static final String[] SENSITIVE = {"부모님", "한식", "사진 위주"};

		@Test
		@DisplayName("AC-L1 INFO 1줄에 stage 가 있고 동반자·취향 값은 어떤 로그에도 없다")
		void logsStageWithoutPersonalValues() {
			NationalParkCourse easy = course(1L, Difficulty.EASY);
			given(courseRepository.findCandidates(any(), any())).willReturn(List.of(easy));

			try (LogCapture logs = LogCapture.of(CandidateSearchService.class)) {
				search(session(ParkName.NAEJANGSAN, null, "부모님", "한식", "사진 위주"));

				List<ILoggingEvent> stageLines = logs.eventsContaining("stage=");
				assertThat(stageLines).hasSize(1);
				assertThat(stageLines.get(0).getLevel()).isEqualTo(Level.INFO);
				assertThat(stageLines.get(0).getFormattedMessage()).contains("stage=ALL_CONDITIONS");
				assertThat(logs.fullTexts()).allSatisfy(text -> assertThat(text).doesNotContain(SENSITIVE));
			}
		}

		@Test
		@DisplayName("AC-L1 THEME_FALLBACK 이면 themes=<개수> 를 남기고 테마 ID 값은 남기지 않는다")
		void logsThemeCountWithoutIds() {
			ThemeCard first = theme(4242L);
			ThemeCard second = theme(5353L);
			given(themeCardRepository.findByRegionOrRegionIsNullOrderBySortOrderAsc(ParkName.NAEJANGSAN))
					.willReturn(List.of(first, second));

			try (LogCapture logs = LogCapture.of(CandidateSearchService.class)) {
				search(session(ParkName.NAEJANGSAN, null, "부모님", "한식", "사진 위주"));

				List<ILoggingEvent> stageLines = logs.eventsContaining("stage=");
				assertThat(stageLines).hasSize(1);
				assertThat(stageLines.get(0).getLevel()).isEqualTo(Level.INFO);
				assertThat(stageLines.get(0).getFormattedMessage())
						.contains("stage=THEME_FALLBACK")
						.contains("themes=2");
				assertThat(logs.fullTexts()).allSatisfy(text -> assertThat(text)
						.doesNotContain(SENSITIVE)
						.doesNotContain("4242", "5353"));
			}
		}
	}

	@Nested
	@DisplayName("M. 좌표 없는 코스 (V6 이후 national_park_course.lat·lng NULL 허용)")
	class MissingCoordinates {

		private NationalParkCourse courseAt(long id, GeoPoint point) {
			NationalParkCourse course = course(id, Difficulty.EASY);
			given(course.getPoint()).willReturn(point);
			return course;
		}

		@Test
		@DisplayName("AC-M1 좌표가 없거나 하나만 있는 코스는 후보에서 빠지고 좌표 있는 코스만 남는다")
		void excludesCoursesWithoutCoordinates() {
			NationalParkCourse noPoint = courseAt(1L, null);
			NationalParkCourse noLat = courseAt(2L, new GeoPoint(null, NAEJANG_ANCHOR.lng()));
			NationalParkCourse noLng = courseAt(4L, new GeoPoint(NAEJANG_ANCHOR.lat(), null));
			NationalParkCourse valid = course(3L, Difficulty.EASY);
			given(courseRepository.findCandidates(any(), any())).willReturn(List.of(noPoint, noLat, noLng, valid));

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			assertThat(set.candidates())
					.filteredOn(candidate -> candidate.category() == PlaceCategory.TRAIL)
					.extracting(PlaceCandidateDto::placeRefId)
					.containsExactly(3L);
		}

		@Test
		@DisplayName("AC-M2 좌표 없는 코스만 있으면 권역 대표 좌표를 기준으로 POI 를 찾고 탐방 후보는 없다")
		void usesRegionAnchorWhenNoCourseHasCoordinates() {
			NationalParkCourse noPoint = courseAt(1L, null);
			given(courseRepository.findCandidates(any(), any())).willReturn(List.of(noPoint));
			LocalPoi food = poi(10L, null);
			given(poiRepository.findInBoundingBox(any(), any(), anyDouble(), anyDouble(), anyDouble(), anyDouble()))
					.willReturn(List.of(food));
			BoundingBox expected = BoundingBox.around(NAEJANG_ANCHOR);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			assertThat(set.stage()).isEqualTo(RelaxationStage.ALL_CONDITIONS);
			assertThat(set.candidates()).extracting(PlaceCandidateDto::category).doesNotContain(PlaceCategory.TRAIL);
			assertThat(set.candidates()).extracting(PlaceCandidateDto::placeRefId).containsExactly(10L);
			verify(poiRepository).findInBoundingBox(eq(RegionName.JEONGEUP), anyCollection(), eq(expected.minLat()),
					eq(expected.maxLat()), eq(expected.minLng()), eq(expected.maxLng()));
		}

		@Test
		@DisplayName("AC-M3 좌표 없는 코스뿐이고 POI 도 없으면 0건으로 보고 완화를 거쳐 테마 폴백한다")
		void treatsCoordinatelessCoursesAsNoCandidates() {
			NationalParkCourse noPoint = courseAt(1L, null);
			given(courseRepository.findCandidates(any(), any())).willReturn(List.of(noPoint));

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			assertThat(set.stage()).isEqualTo(RelaxationStage.THEME_FALLBACK);
			assertThat(set.candidates()).isEmpty();
			verify(courseRepository, times(3)).findCandidates(any(), any());
		}
	}

	@Nested
	@DisplayName("U. 일정 후보 부적합 장소 제외")
	class Unsuitable {

		private LocalPoi named(long id, PoiCategory category, String name) {
			LocalPoi poi = poi(id, null);
			given(poi.getCategory()).willReturn(category);
			given(poi.getName()).willReturn(name);
			return poi;
		}

		@Test
		@DisplayName("AC-U1 주유소·편의점 같은 상권과 주점·노래방 같은 식음은 후보에서 빠지고, 시장·식당은 남는다")
		void dropsUnsuitablePois() {
			List<LocalPoi> pois = List.of(
					named(1L, PoiCategory.COMMERCIAL, "한결주유소"),
					named(2L, PoiCategory.COMMERCIAL, "씨유정읍역점"),
					named(3L, PoiCategory.COMMERCIAL, "샘고을시장"),
					named(4L, PoiCategory.FOOD, "황진이주점"),
					named(5L, PoiCategory.FOOD, "판도라노래"),
					named(6L, PoiCategory.FOOD, "국화회관"));
			given(poiRepository.findInBoundingBox(any(), any(), anyDouble(), anyDouble(), anyDouble(), anyDouble()))
					.willReturn(pois);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			assertThat(set.candidates()).extracting(PlaceCandidateDto::placeRefId).containsExactlyInAnyOrder(3L, 6L);
		}

		@Test
		@DisplayName("AC-U2 부적합 장소만 있으면 POI 0건으로 보고 다음 완화 단계로 넘어간다")
		void unsuitableOnlyCountsAsNoCandidates() {
			List<LocalPoi> gasStationOnly = List.of(named(1L, PoiCategory.COMMERCIAL, "한결주유소"));
			given(poiRepository.findInBoundingBox(any(), any(), anyDouble(), anyDouble(), anyDouble(), anyDouble()))
					.willReturn(gasStationOnly);

			CandidateSetDto set = search(session(ParkName.NAEJANGSAN));

			assertThat(set.stage()).isEqualTo(RelaxationStage.THEME_FALLBACK);
			assertThat(set.candidates()).isEmpty();
		}
	}

	@Nested
	@DisplayName("P. 동반자 라벨(tags 의 개인·부모님) 가산")
	class CompanionLabel {

		private LocalPoi labeled(long id, String tags) {
			LocalPoi poi = poi(id, null);
			given(poi.getTags()).willReturn(tags);
			return poi;
		}

		private List<PlaceCandidateDto> foods(String companion, LocalPoi... pois) {
			List<LocalPoi> found = List.of(pois);
			given(poiRepository.findInBoundingBox(any(), any(), anyDouble(), anyDouble(), anyDouble(), anyDouble()))
					.willReturn(found);
			return search(session(ParkName.NAEJANGSAN, null, companion, null, null)).candidates();
		}

		@Test
		@DisplayName("AC-P1 혼자면 '개인' 라벨, 부모님이면 '부모님' 라벨 장소가 앞서고 라벨 없는 장소도 남는다")
		void companionLabelRanksFirst() {
			assertThat(foods("혼자", labeled(1L, null), labeled(2L, "부모님"), labeled(3L, "개인")))
					.extracting(PlaceCandidateDto::placeRefId).containsExactly(3L, 1L, 2L);
			assertThat(foods("부모님", labeled(1L, null), labeled(2L, "부모님"), labeled(3L, "개인")))
					.extracting(PlaceCandidateDto::placeRefId).containsExactly(2L, 1L, 3L);
		}

		@Test
		@DisplayName("AC-P2 '개인, 부모님' 공통 라벨은 두 동반자 모두 태그 1개 일치만큼 가산한다")
		void sharedLabelMatchesBoth() {
			for (String companion : List.of("혼자", "부모님")) {
				List<PlaceCandidateDto> result = foods(companion, labeled(1L, null), labeled(2L, "개인, 부모님"));
				assertThat(result.get(0).placeRefId()).isEqualTo(2L);
				assertThat(result.get(0).score() - result.get(1).score())
						.isCloseTo(CandidateScorer.TAG_MATCH_BONUS, within(1e-9));
			}
		}

		private LocalPoi labeledAt(long id, String tags, double dLat) {
			LocalPoi poi = labeled(id, tags);
			given(poi.getPoint()).willReturn(new GeoPoint(NAEJANG_ANCHOR.lat() + dLat, NAEJANG_ANCHOR.lng()));
			return poi;
		}

		@Test
		@DisplayName("AC-P4 라벨 장소보다 가까운 무라벨 장소는 빠지고, 남은 자리는 더 먼 장소로 채워 3곳을 유지한다")
		void dropsNearerUnlabeledAndFillsWithFarther() {
			assertThat(foods("부모님", labeledAt(1L, null, 0.005), labeledAt(2L, "부모님", 0.02),
					labeledAt(3L, null, 0.025), labeledAt(4L, null, 0.03), labeledAt(5L, null, 0.035)))
					.extracting(PlaceCandidateDto::placeRefId).containsExactly(2L, 3L, 4L);
		}

		@Test
		@DisplayName("AC-P5 라벨 장소가 여럿이면 가장 가까운 라벨이 기준이고 라벨 장소는 모두 남는다")
		void nearestLabelIsTheThreshold() {
			assertThat(foods("부모님", labeledAt(1L, null, 0.005), labeledAt(2L, "부모님", 0.04),
					labeledAt(3L, "부모님", 0.01), labeledAt(4L, null, 0.015)))
					.extracting(PlaceCandidateDto::placeRefId).containsExactlyInAnyOrder(2L, 3L, 4L);
		}

		@Test
		@DisplayName("AC-P6 동반자와 다른 라벨만 있으면 가까운 순서 그대로다")
		void otherLabelDoesNotNarrow() {
			assertThat(foods("혼자", labeledAt(1L, null, 0.005), labeledAt(2L, "부모님", 0.02),
					labeledAt(3L, null, 0.03)))
					.extracting(PlaceCandidateDto::placeRefId).containsExactly(1L, 2L, 3L);
		}

		@Test
		@DisplayName("AC-P3 라벨이 없는 동반자(친구)나 동반자 미선택이면 점수와 순서가 바뀌지 않는다")
		void noBonusForOtherCompanions() {
			for (String companion : Arrays.asList("친구", null)) {
				List<PlaceCandidateDto> result = foods(companion, labeled(1L, null), labeled(2L, "개인, 부모님"));
				assertThat(result).extracting(PlaceCandidateDto::placeRefId).containsExactly(1L, 2L);
				assertThat(result.get(0).score()).isEqualTo(result.get(1).score());
			}
		}
	}
}
