package com.npjourney.pipeline.search;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.Difficulty;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PoiCategory;
import com.npjourney.common.enums.RegionName;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.pipeline.orchestration.OrchestrationFixtures;
import com.npjourney.session.dto.SessionConditionRequestDto;
import com.npjourney.session.entity.SessionCondition;
import java.util.List;
import java.util.concurrent.atomic.AtomicLong;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * search 슬라이스 테스트 공통 픽스처(Handoff 6.0). 엔티티 팩토리가 durationMin·tags·suitable_for 를
 * 설정하지 못하므로 JdbcTemplate INSERT … RETURNING 으로 적재한다. DB 값은 enum 의 dbValue() 를 쓴다.
 */
final class SearchFixtures {

	static final GeoPointDto NAEJANG_ANCHOR = new GeoPointDto(35.4880, 126.8860);
	static final GeoPointDto DEOGYU_ANCHOR = new GeoPointDto(35.8640, 127.7420);
	/** 기준 좌표에서 이 값 이내면 반경 상자 안. */
	static final double INSIDE = 0.03;
	/** 기준 좌표에서 이 값만큼 떨어지면 반경 상자 밖. */
	static final double OUTSIDE = 0.06;
	/** 내장산 대표 상자 밖의 코스 좌표(AC-A13·B2·B3). */
	static final GeoPointDto FAR_COURSE_POINT = new GeoPointDto(35.60, 126.95);

	private static final String SOURCE_URL_PREFIX = "https://example.test/";
	private static final AtomicLong SESSION_SEQ = new AtomicLong();

	/** feature/data-place-seed:data/seed/public 의 local_poi 20행(tags·suitable_for 공란, 모두 PLAN_B_공공). */
	static final List<SeedPoi> SEED_POIS = List.of(
			new SeedPoi(RegionName.JEONGEUP, PoiCategory.SIGHTSEEING, "내장사(정읍)", 35.4892303275, 126.9027503052),
			new SeedPoi(RegionName.JEONGEUP, PoiCategory.SIGHTSEEING, "동학농민혁명기념관", 35.6337025408, 126.8301159368),
			new SeedPoi(RegionName.JEONGEUP, PoiCategory.EXPERIENCE, "내장산 케이블카", 35.48671503139136, 126.9086141929941),
			new SeedPoi(RegionName.JEONGEUP, PoiCategory.EXPERIENCE, "고택문화체험관", 35.6166039952, 127.0201949462),
			new SeedPoi(RegionName.JEONGEUP, PoiCategory.FOOD, "국화회관", 35.5701103940233, 126.845535548704),
			new SeedPoi(RegionName.JEONGEUP, PoiCategory.FOOD, "녹원전통찻집", 35.5831277581, 126.8580940089),
			new SeedPoi(RegionName.JEONGEUP, PoiCategory.LODGING, "내장산국민여가캠핑장", 35.5240318204, 126.8959805753),
			new SeedPoi(RegionName.JEONGEUP, PoiCategory.LODGING, "금강두승산글램핑", 35.5937555334, 126.7957904819),
			new SeedPoi(RegionName.JEONGEUP, PoiCategory.COMMERCIAL, "샘고을시장", 35.5634459971986, 126.855774263702),
			new SeedPoi(RegionName.JEONGEUP, PoiCategory.COMMERCIAL, "정읍 연지시장", 35.5737, 126.8471),
			new SeedPoi(RegionName.MUJU, PoiCategory.SIGHTSEEING, "무주 반디랜드", 36.0122449953, 127.7614843373),
			new SeedPoi(RegionName.MUJU, PoiCategory.SIGHTSEEING, "태권도원", 36.0093077233, 127.7786573524),
			new SeedPoi(RegionName.MUJU, PoiCategory.EXPERIENCE, "무주덕유산리조트 스키장", 35.8790365500748, 127.744358608182),
			new SeedPoi(RegionName.MUJU, PoiCategory.EXPERIENCE, "무주머루와인동굴", 35.9649198971375, 127.697516279684),
			new SeedPoi(RegionName.MUJU, PoiCategory.FOOD, "천마루", 35.8329326323, 127.6806389816),
			new SeedPoi(RegionName.MUJU, PoiCategory.FOOD, "별미가든", 35.9069619601, 127.7719122326),
			new SeedPoi(RegionName.MUJU, PoiCategory.LODGING, "무주덕유산리조트 호텔티롤", 35.8897544818349, 127.731373439132),
			new SeedPoi(RegionName.MUJU, PoiCategory.LODGING, "덕유대오토캠핑장", 35.8900750128, 127.7732125726),
			new SeedPoi(RegionName.MUJU, PoiCategory.COMMERCIAL, "무주반딧불시장", 36.0046060287, 127.6534555019),
			new SeedPoi(RegionName.MUJU, PoiCategory.COMMERCIAL, "무주안성시장", 35.8662117046, 127.6534766109));

	private SearchFixtures() {
	}

	record SeedPoi(RegionName region, PoiCategory category, String name, double lat, double lng) {
	}

	/** 테스트 트랜잭션 안에서 장소·테마 테이블을 비운다(롤백되므로 다른 테스트에 영향 없음). */
	static void clearPlacesAndThemes(JdbcTemplate jdbc) {
		jdbc.update("delete from theme_card_course");
		jdbc.update("delete from theme_card");
		jdbc.update("delete from local_poi");
		jdbc.update("delete from national_park_course");
	}

	static long insertCourse(JdbcTemplate jdbc, ParkName park, String name, Difficulty difficulty,
			Integer durationMin, double lat, double lng, DataSource source) {
		return jdbc.queryForObject("""
				insert into national_park_course
				    (park_name, region, course_name, difficulty, duration_min, lat, lng, source, source_url)
				values (?, ?, ?, ?, ?, ?, ?, ?, ?)
				returning course_id
				""", Long.class, park.dbValue(), park.region().dbValue(), name, difficulty.dbValue(), durationMin,
				lat, lng, source.dbValue(), SOURCE_URL_PREFIX + name);
	}

	static long insertPoi(JdbcTemplate jdbc, RegionName region, PoiCategory category, String name, String tags,
			String suitableFor, double lat, double lng, DataSource source) {
		return jdbc.queryForObject("""
				insert into local_poi (region, category, name, tags, suitable_for, lat, lng, source, source_url)
				values (?, ?, ?, ?, ?, ?, ?, ?, ?)
				returning poi_id
				""", Long.class, region.dbValue(), category.dbValue(), name, tags, suitableFor, lat, lng,
				source.dbValue(), SOURCE_URL_PREFIX + name);
	}

	static long insertTheme(JdbcTemplate jdbc, String name, ParkName regionOrNull, int sortOrder) {
		return jdbc.queryForObject("""
				insert into theme_card (theme_name, region, sort_order)
				values (?, ?, ?)
				returning theme_id
				""", Long.class, name, regionOrNull == null ? null : regionOrNull.dbValue(), sortOrder);
	}

	static void insertSeedPois(JdbcTemplate jdbc) {
		for (SeedPoi seed : SEED_POIS) {
			insertPoi(jdbc, seed.region(), seed.category(), seed.name(), null, null, seed.lat(), seed.lng(),
					DataSource.PLAN_B_PUBLIC);
		}
	}

	static String sourceUrlOf(String name) {
		return SOURCE_URL_PREFIX + name;
	}

	/** tripwire(getUser·getTheme 호출 시 AssertionError)를 감싼 세션. */
	static SessionCondition session(ParkName region, WalkLevel walk, String companion, String foodPref,
			String travelStyle) {
		return session(region, walk, companion, foodPref, travelStyle, null);
	}

	static SessionCondition session(ParkName region, WalkLevel walk, String companion, String foodPref,
			String travelStyle, DurationType durationType) {
		SessionCondition session = SessionCondition.create("s-search-" + SESSION_SEQ.incrementAndGet(), null);
		session.applyForm(new SessionConditionRequestDto(null, region, null, companion, foodPref, null, durationType,
				null, null, null, null, null, null, walk), null);
		session.applyExtracted(new ExtractedConditionDto(null, null, null, null, null, null, travelStyle, null));
		return OrchestrationFixtures.tripwire(session);
	}

	/** 조건 없는(권역만 있는) 세션. */
	static SessionCondition session(ParkName region) {
		return session(region, null, null, null, null);
	}

	static GeoPointDto offset(GeoPointDto base, double dLat, double dLng) {
		return new GeoPointDto(base.lat() + dLat, base.lng() + dLng);
	}
}
