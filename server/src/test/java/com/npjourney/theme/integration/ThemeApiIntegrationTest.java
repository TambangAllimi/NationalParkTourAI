package com.npjourney.theme.integration;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;

import com.npjourney.TestcontainersConfiguration;
import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import java.util.ArrayList;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import tools.jackson.databind.JsonNode;

/**
 * THM-01·02 통합 테스트. 실제 PostgreSQL(Testcontainers)과 Flyway 로 만든 V12 시드 테마 5종을 기준으로 검증한다.
 * 읽기 전용 API 라 데이터를 바꾸지 않는다.
 */
@SpringBootTest
@ActiveProfiles("fake")
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
@DisplayName("THM-01·02 테마 카드 API")
class ThemeApiIntegrationTest {

	private static final String THEMES_URL = "/api/v1/themes";
	/** V12 시드 테마(sort_order 순). 같은 DB 를 쓰는 다른 통합 테스트가 커밋한 테마가 섞여 있어도 이 이름만 본다. */
	private static final List<String> SEED_NAMES = List.of("느긋한 힐링", "가벼운 트레킹", "사진 명소 산책", "가족과 함께", "역사·문화 탐방");

	@Autowired MockMvc mockMvc;
	@Autowired JdbcTemplate jdbc;

	private MvcResult call(String url) throws Exception {
		return mockMvc.perform(get(url)).andReturn();
	}

	/** 응답 목록에서 시드 테마만 원래 순서대로 골라 낸다. */
	private List<JsonNode> seeded(JsonNode themes) {
		List<JsonNode> seeded = new ArrayList<>();
		themes.forEach(theme -> {
			if (SEED_NAMES.contains(theme.get("themeName").stringValue())) {
				seeded.add(theme);
			}
		});
		return seeded;
	}

	private List<String> names(JsonNode themes) {
		return seeded(themes).stream().map(theme -> theme.get("themeName").stringValue()).toList();
	}

	private long themeIdOf(String themeName) {
		return jdbc.queryForObject("select theme_id from theme_card where theme_name = ?", Long.class, themeName);
	}

	@Test
	@DisplayName("THM-01 토큰 없이 전체 목록을 sort_order 순으로 받는다(시드 테마 기준)")
	void listAllWithoutToken() throws Exception {
		JsonNode data = ApiJson.successData(call(THEMES_URL), 200);

		assertThat(names(data)).containsExactly("느긋한 힐링", "가벼운 트레킹", "사진 명소 산책", "가족과 함께", "역사·문화 탐방");
	}

	@Test
	@DisplayName("THM-01 region=NAEJANGSAN 이면 내장산 전용 테마와 권역무관(NULL) 테마만 나온다")
	void listByRegion() throws Exception {
		JsonNode naejangsan = ApiJson.successData(call(THEMES_URL + "?region=NAEJANGSAN"), 200);
		JsonNode deogyusan = ApiJson.successData(call(THEMES_URL + "?region=DEOGYUSAN"), 200);

		assertThat(names(naejangsan)).containsExactly("느긋한 힐링", "가족과 함께", "역사·문화 탐방");
		assertThat(names(deogyusan)).containsExactly("가벼운 트레킹", "사진 명소 산책");
	}

	@Test
	@DisplayName("THM-01 region 이 NAEJANGSAN/DEOGYUSAN 이 아니면 400 INVALID_REQUEST")
	void listWithInvalidRegion() throws Exception {
		ApiJson.error(call(THEMES_URL + "?region=SEOUL"), ErrorCode.INVALID_REQUEST);
	}

	@Test
	@DisplayName("THM-01 '느긋한 힐링' 카드는 Figma D-1·D-1a 에 필요한 값을 모두 담는다")
	void healingCardFields() throws Exception {
		JsonNode healing = seeded(ApiJson.successData(call(THEMES_URL), 200)).get(0);

		assertThat(ApiJson.keys(healing)).isEqualTo(ApiJson.contractKeys("theme.list.json", "/responses/200/data/0"));
		assertThat(healing.get("themeId").longValue()).isEqualTo(themeIdOf("느긋한 힐링"));
		assertThat(healing.get("titleEmoji").stringValue()).isEqualTo("🌿");
		assertThat(healing.get("region").stringValue()).isEqualTo("NAEJANGSAN");
		assertThat(healing.get("summary").stringValue()).isEqualTo("서두르지 않고, 가을 숲의 결을 따라 머무는 여행");
		assertThat(healing.get("introStory").stringValue()).startsWith("많이 걷지 않아도 괜찮은 완경사 길을");
		assertThat(healing.get("imageUrl").stringValue()).isEqualTo("/images/d1/theme_healing.png");
		assertThat(healing.get("estimatedDurationLabel").stringValue()).isEqualTo("약 5시간");
		assertThat(healing.get("difficultyLabel").stringValue()).isEqualTo("쉬움");
		List<String> tags = new ArrayList<>();
		healing.get("tags").forEach(tag -> tags.add(tag.stringValue()));
		assertThat(tags).containsExactly("조각공원 길", "단풍 탐방로", "휴식 공간");
	}

	@Test
	@DisplayName("THM-01 각 카드의 미니 일정(items)이 seq_no 순이고 코스·식음·관광이 섞여 있다")
	void itemsAreOrderedAndMixed() throws Exception {
		JsonNode items = seeded(ApiJson.successData(call(THEMES_URL), 200)).get(0).get("items");

		assertThat(items.size()).isEqualTo(3);
		assertThat(ApiJson.keys(items.get(0)))
				.isEqualTo(ApiJson.contractKeys("theme.list.json", "/responses/200/data/0/items/0"));
		assertThat(items.get(0).get("seqNo").intValue()).isEqualTo(1);
		assertThat(items.get(0).get("placeType").stringValue()).isEqualTo("PARK_COURSE");
		assertThat(items.get(0).get("category").stringValue()).isEqualTo("TRAIL");
		assertThat(items.get(0).get("name").stringValue()).isEqualTo("전망대코스");
		assertThat(items.get(0).get("stayMinutes").intValue()).isEqualTo(40);
		assertThat(items.get(1).get("placeType").stringValue()).isEqualTo("LOCAL_POI");
		assertThat(items.get(1).get("category").stringValue()).isEqualTo("FOOD");
		assertThat(items.get(1).get("name").stringValue()).isEqualTo("정원한정식");
		assertThat(items.get(2).get("category").stringValue()).isEqualTo("SIGHTSEEING");
		assertThat(items.get(2).get("name").stringValue()).isEqualTo("정읍 쌍화차거리");
		assertThat(items.get(2).get("stayMinutes").intValue()).isEqualTo(50);
	}

	@Test
	@DisplayName("THM-01 모든 시드 테마는 미니 일정이 있고 값이 없는 필드도 키는 null 로 내려간다")
	void everySeedThemeHasItemsAndNullableKeys() throws Exception {
		List<JsonNode> data = seeded(ApiJson.successData(call(THEMES_URL), 200));

		data.forEach(theme -> assertThat(theme.get("items").size()).isGreaterThan(0));
		JsonNode trekking = data.get(1);
		assertThat(trekking.has("titleEmoji")).isTrue();
		assertThat(trekking.get("titleEmoji").isNull()).isTrue();
		assertThat(trekking.get("estimatedDurationLabel").isNull()).isTrue();
	}

	@Test
	@DisplayName("THM-01 모든 시드 테마에 대표 사진이 있고, 문구에 '(임시 문구)' 표시가 남아 있지 않다")
	void seedThemesHaveImagesAndNoPlaceholderCopy() throws Exception {
		List<JsonNode> data = seeded(ApiJson.successData(call(THEMES_URL), 200));

		assertThat(data.stream().map(theme -> theme.get("imageUrl").stringValue()).toList()).containsExactly(
				"/images/d1/theme_healing.png", "/images/d1/theme_tracking.png", "/images/d1/theme_photo.png",
				"/images/d1/theme_family.png", "/images/d1/theme_history.png");
		data.forEach(theme -> {
			assertThat(theme.get("summary").stringValue()).doesNotContain("임시 문구");
			assertThat(theme.get("introStory").stringValue()).doesNotContain("임시 문구");
		});
	}

	@Test
	@DisplayName("THM-02 상세는 목록의 같은 테마와 같은 내용이다")
	void detailMatchesList() throws Exception {
		JsonNode fromList = seeded(ApiJson.successData(call(THEMES_URL), 200)).get(0);

		JsonNode detail = ApiJson.successData(call(THEMES_URL + "/" + themeIdOf("느긋한 힐링")), 200);

		assertThat(detail).isEqualTo(fromList);
		assertThat(ApiJson.keys(detail)).isEqualTo(ApiJson.contractKeys("theme.get.json", "/responses/200/data"));
	}

	@Test
	@DisplayName("THM-02 없는 themeId 는 404 THEME_NOT_FOUND")
	void detailNotFound() throws Exception {
		ApiJson.error(call(THEMES_URL + "/999999999"), ErrorCode.THEME_NOT_FOUND);
	}

	@Test
	@DisplayName("THM-02 숫자가 아닌 themeId 는 400 INVALID_REQUEST")
	void detailMalformedId() throws Exception {
		ApiJson.error(call(THEMES_URL + "/healing"), ErrorCode.INVALID_REQUEST);
	}
}
