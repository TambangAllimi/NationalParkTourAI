package com.npjourney.theme;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.Difficulty;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.session.integration.SessionIntegrationTestSupport;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.JsonNode;

/**
 * THM-01·02 테마 목록·상세(T1~T7). 테스트 트랜잭션 안에서 테마 표를 비우고 행을 넣는다(롤백되어 다른 테스트에 영향 없음).
 * 토큰 없이 부른다(공개 API).
 */
@Transactional
@DisplayName("THM-01·02 테마 목록·상세 (통합: T1~T7)")
class ThemeApiIntegrationTest extends SessionIntegrationTestSupport {

	private static final String THEMES_URL = "/api/v1/themes";

	@BeforeEach
	void clearThemes() {
		jdbc.update("delete from theme_card_course");
		jdbc.update("delete from theme_card");
	}

	private MvcResult call(String url) throws Exception {
		return mockMvc.perform(get(url)).andReturn();
	}

	private long insertTheme(String name, ParkName regionOrNull, int sortOrder, String introStory,
			String miniTimeline, String imageUrl) {
		Long id = jdbc.queryForObject("""
				insert into theme_card (theme_name, region, intro_story, mini_timeline, image_url, sort_order)
				values (?, ?, ?, ?, ?, ?) returning theme_id
				""", Long.class, name, regionOrNull == null ? null : regionOrNull.dbValue(), introStory, miniTimeline,
				imageUrl, sortOrder);
		return id == null ? -1L : id;
	}

	private long insertCourse(ParkName park, String name, Integer durationMin) {
		Long id = jdbc.queryForObject("""
				insert into national_park_course
				    (park_name, region, course_name, difficulty, distance_km, duration_min, lat, lng, source, source_url)
				values (?, ?, ?, ?, ?, ?, ?, ?, ?, ?) returning course_id
				""", Long.class, park.dbValue(), park.region().dbValue(), name, Difficulty.EASY.dbValue(), 2.5f,
				durationMin, 35.49, 126.88, DataSource.PLAN_A_OFFICIAL.dbValue(), "https://example.test/" + name);
		return id == null ? -1L : id;
	}

	private void link(long themeId, long courseId) {
		jdbc.update("insert into theme_card_course (theme_id, course_id) values (?, ?)", themeId, courseId);
	}

	private static List<String> names(JsonNode list) {
		List<String> names = new ArrayList<>();
		list.forEach(theme -> names.add(theme.get("themeName").stringValue()));
		return names;
	}

	@Test
	@DisplayName("T1 테마가 없으면 data=[] (임의 데이터를 만들지 않는다)")
	void emptyList() throws Exception {
		JsonNode data = ApiJson.successData(call(THEMES_URL), 200);

		assertThat(data.isArray()).isTrue();
		assertThat(data.size()).isZero();
	}

	@Test
	@DisplayName("T2 전체 목록은 sort_order 오름차순(같으면 themeId), 키가 계약(theme.list.json)과 같고 코스 요약이 붙는다")
	void listsAllInSortOrder() throws Exception {
		long healing = insertTheme("힐링", ParkName.NAEJANGSAN, 2, "스토리", "탐방→식사", null);
		insertTheme("단풍", null, 1, null, null, "/images/themes/a.png");
		insertTheme("설경", ParkName.DEOGYUSAN, 2, null, null, null);
		long courseB = insertCourse(ParkName.NAEJANGSAN, "코스B", 120);
		long courseA = insertCourse(ParkName.NAEJANGSAN, "코스A", null);
		link(healing, courseB);
		link(healing, courseA);

		JsonNode data = ApiJson.successData(call(THEMES_URL), 200);

		assertThat(names(data)).containsExactly("단풍", "힐링", "설경");
		JsonNode theme = data.get(1);
		assertThat(ApiJson.keys(theme)).isEqualTo(ApiJson.contractKeys("theme.list.json", "/responses/200/data/0"));
		assertThat(theme.get("themeId").longValue()).isEqualTo(healing);
		assertThat(theme.get("region").stringValue()).isEqualTo("NAEJANGSAN");
		assertThat(theme.get("introStory").stringValue()).isEqualTo("스토리");
		assertThat(theme.get("imageUrl").isNull()).isTrue();
		JsonNode courses = theme.get("courses");
		assertThat(courses.size()).isEqualTo(2);
		assertThat(courses.get(0).get("courseId").longValue()).isEqualTo(Math.min(courseA, courseB));
		assertThat(ApiJson.keys(courses.get(0)))
				.isEqualTo(ApiJson.contractKeys("theme.list.json", "/responses/200/data/0/courses/0"));
		assertThat(data.get(0).get("region").isNull()).isTrue();
		assertThat(data.get(0).get("courses").size()).isZero();
	}

	@Test
	@DisplayName("T3 region 을 주면 그 권역 + 권역 무관(NULL) 테마만")
	void filtersByRegion() throws Exception {
		insertTheme("힐링", ParkName.NAEJANGSAN, 1, null, null, null);
		insertTheme("단풍", null, 2, null, null, null);
		insertTheme("설경", ParkName.DEOGYUSAN, 3, null, null, null);

		JsonNode data = ApiJson.successData(call(THEMES_URL + "?region=DEOGYUSAN"), 200);

		assertThat(names(data)).containsExactly("단풍", "설경");
	}

	@Test
	@DisplayName("T4 잘못된 region 은 400 INVALID_REQUEST")
	void rejectsUnknownRegion() throws Exception {
		ApiJson.error(call(THEMES_URL + "?region=JIRISAN"), ErrorCode.INVALID_REQUEST);
	}

	@Test
	@DisplayName("T5 상세는 테마 한 건 + 코스, 키가 계약(theme.get.json)과 같다")
	void getsOne() throws Exception {
		long themeId = insertTheme("힐링", ParkName.NAEJANGSAN, 1, "스토리", "탐방→식사", null);
		long courseId = insertCourse(ParkName.NAEJANGSAN, "코스A", 90);
		link(themeId, courseId);

		JsonNode data = ApiJson.successData(call(THEMES_URL + "/" + themeId), 200);

		assertThat(ApiJson.keys(data)).isEqualTo(ApiJson.contractKeys("theme.get.json", "/responses/200/data"));
		assertThat(data.get("themeName").stringValue()).isEqualTo("힐링");
		assertThat(data.get("miniTimeline").stringValue()).isEqualTo("탐방→식사");
		JsonNode course = data.get("courses").get(0);
		assertThat(course.get("courseId").longValue()).isEqualTo(courseId);
		assertThat(course.get("courseName").stringValue()).isEqualTo("코스A");
		assertThat(course.get("durationMin").intValue()).isEqualTo(90);
		assertThat(course.get("parkName").stringValue()).isEqualTo("NAEJANGSAN");
	}

	@Test
	@DisplayName("T6 없는 테마는 404 THEME_NOT_FOUND")
	void unknownTheme() throws Exception {
		ApiJson.errorWithDefaultMessage(call(THEMES_URL + "/987654321"), ErrorCode.THEME_NOT_FOUND);
	}

	@Test
	@DisplayName("T7 숫자가 아닌 themeId 는 400 INVALID_REQUEST")
	void nonNumericThemeId() throws Exception {
		ApiJson.error(call(THEMES_URL + "/healing"), ErrorCode.INVALID_REQUEST);
	}
}
