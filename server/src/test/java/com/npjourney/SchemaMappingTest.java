package com.npjourney;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.embeddable.PlaceRef;
import com.npjourney.common.embeddable.SourceInfo;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.Difficulty;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.EditType;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.PoiCategory;
import com.npjourney.common.enums.RegionName;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.entity.JourneyEditLog;
import com.npjourney.journey.entity.JourneyItem;
import com.npjourney.journey.repository.JourneyEditLogRepository;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.place.entity.LocalPoi;
import com.npjourney.place.entity.NationalParkCourse;
import com.npjourney.place.repository.LocalPoiRepository;
import com.npjourney.place.repository.NationalParkCourseRepository;
import com.npjourney.record.entity.EventLog;
import com.npjourney.record.entity.Photo;
import com.npjourney.record.entity.TravelStory;
import com.npjourney.record.repository.EventLogRepository;
import com.npjourney.record.repository.PhotoRepository;
import com.npjourney.record.repository.TravelStoryRepository;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.session.repository.SessionConditionRepository;
import com.npjourney.theme.entity.ThemeCard;
import com.npjourney.theme.entity.ThemeCardItem;
import com.npjourney.theme.repository.ThemeCardItemRepository;
import com.npjourney.theme.repository.ThemeCardRepository;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.entity.UserProfile;
import com.npjourney.user.repository.AppUserRepository;
import com.npjourney.user.repository.UserProfileRepository;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.context.annotation.Import;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import jakarta.persistence.EntityManager;

/** Flyway 로 만든 실제 PostgreSQL 스키마(v6)와 엔티티 매핑이 맞는지 검증한다. */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import(TestcontainersConfiguration.class)
@DisplayName("스키마 v6 ↔ 엔티티 매핑")
class SchemaMappingTest {

	@Autowired EntityManager em;
	@Autowired JdbcTemplate jdbc;
	@Autowired AppUserRepository userRepository;
	@Autowired UserProfileRepository profileRepository;
	@Autowired SessionConditionRepository sessionRepository;
	@Autowired JourneyRepository journeyRepository;
	@Autowired JourneyEditLogRepository editLogRepository;
	@Autowired NationalParkCourseRepository courseRepository;
	@Autowired LocalPoiRepository poiRepository;
	@Autowired ThemeCardRepository themeRepository;
	@Autowired ThemeCardItemRepository themeItemRepository;
	@Autowired PhotoRepository photoRepository;
	@Autowired TravelStoryRepository storyRepository;
	@Autowired EventLogRepository eventLogRepository;

	private AppUser saveGuest() {
		return userRepository.save(AppUser.createGuest(UUID.randomUUID().toString()));
	}

	private JourneyItem item(int seq, String name) {
		return JourneyItem.create(seq, new PlaceRef(PlaceType.PARK_COURSE, (long) seq), name,
				new GeoPoint(35.49, 126.89), PlaceCategory.TRAIL,
				new SourceInfo(DataSource.PLAN_A_OFFICIAL, null), AddedVia.INITIAL);
	}

	private Journey saveJourneyWithTwoItems() {
		AppUser user = saveGuest();
		Journey journey = Journey.create(user, null, ParkName.NAEJANGSAN, "내장산 당일", DurationType.DAY_TRIP,
				TransportType.PRIVATE_CAR, null);
		journey.addItem(item(1, "우화정"));
		journey.addItem(item(2, "단풍터널"));
		Journey saved = journeyRepository.saveAndFlush(journey);
		em.clear();
		return saved;
	}

	@Test
	@DisplayName("게스트와 회원 사용자가 저장되고 아이디로 조회된다")
	void appUserRoundTrip() {
		userRepository.save(AppUser.createMember("u-member", "chaehyeon", "{bcrypt}hash"));
		AppUser guest = saveGuest();
		em.flush();
		em.clear();

		AppUser member = userRepository.findByLoginId("chaehyeon").orElseThrow();
		assertThat(member.isGuest()).isFalse();
		assertThat(member.getCreatedAt()).isNotNull();
		assertThat(userRepository.findById(guest.getUserId()).orElseThrow().isGuest()).isTrue();
	}

	@Test
	@DisplayName("게스트를 회원으로 승격해도 user_id 는 유지된다")
	void upgradeKeepsUserId() {
		AppUser guest = saveGuest();
		guest.upgradeToMember("newbie", "{bcrypt}hash");
		em.flush();
		em.clear();

		AppUser upgraded = userRepository.findByLoginId("newbie").orElseThrow();
		assertThat(upgraded.getUserId()).isEqualTo(guest.getUserId());
		assertThat(upgraded.isGuest()).isFalse();
	}

	@Test
	@DisplayName("로그인 정보 없는 회원은 CHECK 제약에 걸린다")
	void memberWithoutLoginViolatesCheck() {
		userRepository.save(AppUser.createMember("u-bad", null, null));

		assertThatThrownBy(() -> em.flush())
				.hasStackTraceContaining("chk_app_user_member_login");
	}

	@Test
	@DisplayName("같은 로그인 아이디는 중복 저장할 수 없다")
	void duplicateLoginId() {
		userRepository.saveAndFlush(AppUser.createMember("u1", "same", "h"));

		assertThatThrownBy(() -> userRepository.saveAndFlush(AppUser.createMember("u2", "same", "h")))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	@DisplayName("프로필이 사용자 PK 를 공유해 저장된다")
	void profileSharesPrimaryKey() {
		AppUser user = saveGuest();
		UserProfile profile = UserProfile.create(user);
		profile.update(com.npjourney.common.enums.StaminaLevel.LIGHT, "힐링,사진", "한식", TransportType.PRIVATE_CAR, "문화");
		profileRepository.saveAndFlush(profile);
		em.clear();

		UserProfile found = profileRepository.findById(user.getUserId()).orElseThrow();
		assertThat(found.getStaminaLevel()).isEqualTo(com.npjourney.common.enums.StaminaLevel.LIGHT);
		assertThat(found.getInterests()).isEqualTo("문화");
	}

	@Test
	@DisplayName("세션 조건이 출발지 좌표와 함께 저장된다")
	void sessionConditionRoundTrip() {
		AppUser user = saveGuest();
		SessionCondition session = sessionRepository.saveAndFlush(SessionCondition.create("s-1", user));
		em.clear();

		SessionCondition found = sessionRepository.findById("s-1").orElseThrow();
		assertThat(found.getUser().getUserId()).isEqualTo(user.getUserId());
		assertThat(found.getCreatedAt()).isNotNull();
		assertThat(sessionRepository.findByUser_UserIdOrderByCreatedAtDesc(user.getUserId())).hasSize(1);
	}

	@Test
	@DisplayName("단체버스 이동수단은 스키마에서 거부된다")
	void groupBusRejectedBySchema() {
		AppUser user = saveGuest();
		em.flush();

		assertThatThrownBy(() -> jdbc.update(
				"insert into session_condition(session_id, user_id, transport) values (?, ?, '단체버스')",
				"s-bus", user.getUserId())).isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	@DisplayName("예산·숙박·단체 관련 컬럼과 테이블은 v6 에 없다")
	void removedColumnsAreGone() {
		Integer removedColumns = jdbc.queryForObject("""
				select count(*) from information_schema.columns
				where table_name = 'session_condition'
				  and column_name in ('budget', 'accommodation_needed', 'accommodation_type')
				""", Integer.class);
		Integer groupMeta = jdbc.queryForObject(
				"select count(*) from information_schema.tables where table_name = 'group_meta'", Integer.class);

		assertThat(removedColumns).isZero();
		assertThat(groupMeta).isZero();
	}

	@Test
	@DisplayName("Journey 와 일정 항목이 스냅샷 값과 함께 저장되고 순서대로 조회된다")
	void journeyWithItems() {
		Journey saved = saveJourneyWithTwoItems();

		Journey found = journeyRepository.findWithItemsByJourneyId(saved.getJourneyId()).orElseThrow();
		assertThat(found.getStatus()).isEqualTo(JourneyStatus.PLANNING);
		assertThat(found.getItems()).extracting(JourneyItem::getSeqNo).containsExactly(1, 2);
		assertThat(found.getItems().get(0).getPoint().getLat()).isEqualTo(35.49);
		assertThat(found.getItems().get(0).getSourceInfo().getSource()).isEqualTo(DataSource.PLAN_A_OFFICIAL);
		assertThat(found.getUpdatedAt()).isNotNull();
	}

	@Test
	@DisplayName("한 트랜잭션 안에서 순서를 교환해도 UNIQUE(DEFERRABLE) 제약을 통과한다")
	void swapSeqNoWithinTransaction() {
		Journey saved = saveJourneyWithTwoItems();
		UUID id = saved.getJourneyId();

		jdbc.update("update journey_item set seq_no = 2 where journey_id = ? and place_name = '우화정'", id);
		jdbc.update("update journey_item set seq_no = 1 where journey_id = ? and place_name = '단풍터널'", id);
		// 교환이 끝난 최종 상태가 제약을 만족하는지 커밋 전에 직접 검사한다(테스트는 롤백되므로)
		jdbc.execute("set constraints all immediate");

		List<String> names = jdbc.queryForList(
				"select place_name from journey_item where journey_id = ? order by seq_no", String.class, id);
		assertThat(names).containsExactly("단풍터널", "우화정");
	}

	@Test
	@DisplayName("같은 순서 번호를 가진 항목은 커밋 시점에 거부된다")
	void duplicateSeqNoRejected() {
		AppUser user = saveGuest();
		Journey journey = Journey.create(user, null, ParkName.DEOGYUSAN, "무주", DurationType.ONE_NIGHT,
				TransportType.PRIVATE_CAR, null);
		journey.addItem(item(1, "A"));
		journey.addItem(item(1, "B"));

		journeyRepository.saveAndFlush(journey);

		assertThatThrownBy(() -> jdbc.execute("set constraints all immediate"))
				.isInstanceOf(DataIntegrityViolationException.class)
				.hasMessageContaining("uq_journey_item_seq");
	}

	@Test
	@DisplayName("Journey 를 삭제하면 일정 항목도 함께 삭제된다")
	void deleteCascadesToItems() {
		Journey saved = saveJourneyWithTwoItems();

		journeyRepository.deleteById(saved.getJourneyId());
		em.flush();

		Integer count = jdbc.queryForObject(
				"select count(*) from journey_item where journey_id = ?", Integer.class, saved.getJourneyId());
		assertThat(count).isZero();
	}

	@Test
	@DisplayName("Journey 상태는 한 단계씩만 바뀌고 건너뛰면 예외가 난다")
	void journeyStatusChange() {
		Journey journey = Journey.create(saveGuest(), null, ParkName.NAEJANGSAN, "t", DurationType.DAY_TRIP,
				TransportType.PRIVATE_CAR, null);

		journey.changeStatus(JourneyStatus.IN_PROGRESS);
		assertThat(journey.getStatus()).isEqualTo(JourneyStatus.IN_PROGRESS);

		assertThatThrownBy(() -> journey.changeStatus(JourneyStatus.PLANNING))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_STATUS_TRANSITION));
	}

	@Test
	@DisplayName("수정 이력의 스냅샷이 JSON 객체로 저장된다")
	void editLogStoresRealJson() {
		Journey saved = saveJourneyWithTwoItems();
		Journey journey = journeyRepository.findById(saved.getJourneyId()).orElseThrow();
		editLogRepository.saveAndFlush(JourneyEditLog.of(journey, EditType.REPLAN, "피곤해요", "REDUCE_WALK,ADD_REST",
				"[{\"seq\":1}]", "[{\"seq\":2}]"));

		String type = jdbc.queryForObject(
				"select jsonb_typeof(before_snapshot) from journey_edit_log where journey_id = ?", String.class,
				saved.getJourneyId());
		assertThat(type).isEqualTo("array");
	}

	@Test
	@DisplayName("탐방코스가 저장되고 검색 벡터가 DB 에서 자동 생성된다")
	void courseWithGeneratedSearchVector() {
		NationalParkCourse course = courseRepository.saveAndFlush(NationalParkCourse.create(ParkName.NAEJANGSAN,
				RegionName.JEONGEUP, "내장산 단풍터널 코스", Difficulty.EASY, new GeoPoint(35.49, 126.89),
				new SourceInfo(DataSource.PLAN_A_OFFICIAL, "https://example.com")));
		em.clear();

		NationalParkCourse found = courseRepository.findById(course.getCourseId()).orElseThrow();
		assertThat(found.getExternalRef().getProvider()).isEqualTo("MANUAL");
		Boolean hasVector = jdbc.queryForObject(
				"select search_vector is not null from national_park_course where course_id = ?", Boolean.class,
				course.getCourseId());
		assertThat(hasVector).isTrue();
	}

	@Test
	@DisplayName("지역 콘텐츠가 저장된다")
	void localPoiRoundTrip() {
		LocalPoi poi = poiRepository.saveAndFlush(LocalPoi.create(RegionName.MUJU, PoiCategory.FOOD, "무주 한식당",
				new GeoPoint(35.9, 127.6), new SourceInfo(DataSource.PLAN_B_TEAM, null)));
		em.clear();

		assertThat(poiRepository.findById(poi.getPoiId()).orElseThrow().getCategory()).isEqualTo(PoiCategory.FOOD);
	}

	@Test
	@DisplayName("테마 카드의 미니 일정이 코스·식음·관광 순서대로 조회된다")
	void themeCardItemMixedMapping() {
		NationalParkCourse course = courseRepository.save(NationalParkCourse.create(ParkName.NAEJANGSAN,
				RegionName.JEONGEUP, "코스", Difficulty.EASY, new GeoPoint(35.4, 126.8),
				new SourceInfo(DataSource.PLAN_A_OFFICIAL, null)));
		LocalPoi food = poiRepository.save(LocalPoi.create(RegionName.JEONGEUP, PoiCategory.FOOD, "정읍 산채한정식",
				new GeoPoint(35.57, 126.85), new SourceInfo(DataSource.PLAN_B_TEAM, null)));
		LocalPoi sight = poiRepository.save(LocalPoi.create(RegionName.JEONGEUP, PoiCategory.SIGHTSEEING, "정읍 쌍화차거리",
				new GeoPoint(35.56, 126.86), new SourceInfo(DataSource.PLAN_B_TEAM, null)));
		ThemeCard theme = themeRepository.save(ThemeCard.create("느긋한 힐링", ParkName.NAEJANGSAN, "스토리", "탐방→식사", null, 1));
		// 일부러 순서를 뒤섞어 저장해도 seq_no 순으로 나와야 한다
		themeItemRepository.save(ThemeCardItem.ofPoi(theme, 3, sight, 50));
		themeItemRepository.save(ThemeCardItem.ofCourse(theme, 1, course, 40));
		themeItemRepository.saveAndFlush(ThemeCardItem.ofPoi(theme, 2, food, 60));
		em.clear();

		List<ThemeCardItem> items = themeItemRepository.findAllWithPlaceByThemeId(theme.getThemeId());

		assertThat(items).extracting(ThemeCardItem::getSeqNo).containsExactly(1, 2, 3);
		assertThat(items).extracting(ThemeCardItem::getPlaceType)
				.containsExactly(PlaceType.PARK_COURSE, PlaceType.LOCAL_POI, PlaceType.LOCAL_POI);
		assertThat(items.get(0).getCourse().getCourseName()).isEqualTo("코스");
		assertThat(items.get(0).getPoi()).isNull();
		assertThat(items.get(1).getPoi().getCategory()).isEqualTo(PoiCategory.FOOD);
		assertThat(items.get(1).getStayMinutes()).isEqualTo(60);
		// 내장산 전용 테마는 덕유산 조회(권역 전용 + 권역무관)에 나오지 않는다
		assertThat(themeRepository.findByRegionOrRegionIsNullOrderBySortOrderAsc(ParkName.DEOGYUSAN))
				.extracting(ThemeCard::getThemeId).doesNotContain(theme.getThemeId());
	}

	@Test
	@DisplayName("V12 시드: 테마 5종이 sort_order 순으로 있고 모두 미니 일정이 있으며 '느긋한 힐링'은 Figma 일정 3개를 가진다")
	void seededThemeCards() {
		List<ThemeCard> themes = themeRepository.findAllByOrderBySortOrderAsc();

		assertThat(themes).extracting(ThemeCard::getThemeName).containsExactly("느긋한 힐링", "가벼운 트레킹",
				"사진 명소 산책", "가족과 함께", "역사·문화 탐방");
		ThemeCard healing = themes.get(0);
		assertThat(healing.getRegion()).isEqualTo(ParkName.NAEJANGSAN);
		assertThat(healing.getTags()).isEqualTo("조각공원 길,단풍 탐방로,휴식 공간");
		assertThat(healing.getEstimatedDurationLabel()).isEqualTo("약 5시간");
		assertThat(healing.getDifficultyLabel()).isEqualTo(Difficulty.EASY);
		assertThat(themes).extracting(ThemeCard::getRegion).containsExactly(ParkName.NAEJANGSAN, ParkName.DEOGYUSAN,
				ParkName.DEOGYUSAN, ParkName.NAEJANGSAN, ParkName.NAEJANGSAN);

		List<ThemeCardItem> items = themeItemRepository.findAllWithPlaceByThemeId(healing.getThemeId());
		assertThat(items).extracting(ThemeCardItem::getPlaceType)
				.containsExactly(PlaceType.PARK_COURSE, PlaceType.LOCAL_POI, PlaceType.LOCAL_POI);
		assertThat(items).extracting(ThemeCardItem::getStayMinutes).containsExactly(40, 60, 50);
		assertThat(items.get(0).getCourse().getCourseName()).isEqualTo("전망대코스");
		assertThat(items.get(1).getPoi().getCategory()).isEqualTo(PoiCategory.FOOD);
		assertThat(items.get(2).getPoi().getName()).isEqualTo("정읍 쌍화차거리");
		assertThat(themes).allSatisfy(t -> assertThat(themeItemRepository.findAllWithPlaceByThemeId(t.getThemeId()))
				.isNotEmpty());
	}

	@Test
	@DisplayName("테마 일정 항목에 place_type 과 맞는 참조가 없으면 거부된다")
	void themeCardItemRequiresMatchingReference() {
		ThemeCard theme = themeRepository.saveAndFlush(ThemeCard.create("가족과 함께", null, null, null, null, 2));

		assertThatThrownBy(() -> jdbc.update(
				"insert into theme_card_item (theme_id, seq_no, place_type) values (?, 1, 'local_poi')",
				theme.getThemeId())).isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	@DisplayName("테마 일정 항목에 코스와 POI 를 동시에 지정하면 거부된다")
	void themeCardItemRejectsBothReferences() {
		ThemeCard theme = themeRepository.saveAndFlush(ThemeCard.create("가족과 함께", null, null, null, null, 2));
		NationalParkCourse course = courseRepository.save(NationalParkCourse.create(ParkName.NAEJANGSAN,
				RegionName.JEONGEUP, "코스", Difficulty.EASY, new GeoPoint(35.4, 126.8),
				new SourceInfo(DataSource.PLAN_A_OFFICIAL, null)));
		LocalPoi poi = poiRepository.saveAndFlush(LocalPoi.create(RegionName.JEONGEUP, PoiCategory.FOOD, "한식당",
				new GeoPoint(35.5, 126.8), new SourceInfo(DataSource.PLAN_B_TEAM, null)));

		assertThatThrownBy(() -> jdbc.update(
				"insert into theme_card_item (theme_id, seq_no, place_type, course_id, poi_id) values (?, 1, 'park_course', ?, ?)",
				theme.getThemeId(), course.getCourseId(), poi.getPoiId()))
				.isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	@DisplayName("같은 테마에서 같은 순서(seq_no)를 두 번 쓸 수 없다")
	void themeCardItemSeqIsUnique() {
		ThemeCard theme = themeRepository.saveAndFlush(ThemeCard.create("가족과 함께", null, null, null, null, 2));
		LocalPoi poi = poiRepository.saveAndFlush(LocalPoi.create(RegionName.MUJU, PoiCategory.FOOD, "무주 한식당",
				new GeoPoint(35.9, 127.6), new SourceInfo(DataSource.PLAN_B_TEAM, null)));
		themeItemRepository.saveAndFlush(ThemeCardItem.ofPoi(theme, 1, poi, 60));

		assertThatThrownBy(() -> jdbc.update(
				"insert into theme_card_item (theme_id, seq_no, place_type, poi_id) values (?, 1, 'local_poi', ?)",
				theme.getThemeId(), poi.getPoiId())).isInstanceOf(DataIntegrityViolationException.class);
	}

	@Test
	@DisplayName("사진, 여행기, 이벤트 로그가 저장되고 JSON payload 가 객체로 보관된다")
	void recordEntities() {
		Journey saved = saveJourneyWithTwoItems();
		Journey journey = journeyRepository.findById(saved.getJourneyId()).orElseThrow();

		photoRepository.save(Photo.create(journey, "/uploads/a.jpg", OffsetDateTime.now(), new GeoPoint(35.4, 126.8)));
		storyRepository.save(TravelStory.create(journey, "오늘의 여행기"));
		eventLogRepository.saveAndFlush(EventLog.of(journey.getUser().getUserId(), null, journey.getJourneyId(),
				"llm_call", "{\"step\":\"A\",\"latency_ms\":842}"));
		em.clear();

		assertThat(photoRepository.findByJourney_JourneyId(saved.getJourneyId())).hasSize(1);
		assertThat(storyRepository.findByJourney_JourneyId(saved.getJourneyId())).isPresent();
		String step = jdbc.queryForObject("select payload->>'step' from event_log where journey_id = ?",
				String.class, saved.getJourneyId());
		assertThat(step).isEqualTo("A");
		assertThat(eventLogRepository.countByEventTypeAndJourneyId("llm_call", saved.getJourneyId())).isEqualTo(1);
	}
}
