package com.npjourney.pipeline.engine;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.enums.PlaceCategory;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.Map;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("StayTimeProperties 병합·검증 (AC-P5~P6)")
class StayTimePropertiesTest {

	private static Map<PlaceCategory, Integer> codeDefaults() {
		Map<PlaceCategory, Integer> minutes = new EnumMap<>(PlaceCategory.class);
		minutes.put(PlaceCategory.TRAIL, 120);
		minutes.put(PlaceCategory.FOOD, 60);
		minutes.put(PlaceCategory.SIGHTSEEING, 60);
		minutes.put(PlaceCategory.EXPERIENCE, 90);
		minutes.put(PlaceCategory.COMMERCIAL, 40);
		minutes.put(PlaceCategory.LODGING, 0);
		return minutes;
	}

	private static Map<PlaceCategory, Integer> codeMinimums() {
		Map<PlaceCategory, Integer> minutes = new EnumMap<>(PlaceCategory.class);
		minutes.put(PlaceCategory.TRAIL, 60);
		minutes.put(PlaceCategory.FOOD, 30);
		minutes.put(PlaceCategory.SIGHTSEEING, 30);
		minutes.put(PlaceCategory.EXPERIENCE, 60);
		minutes.put(PlaceCategory.COMMERCIAL, 20);
		minutes.put(PlaceCategory.LODGING, 0);
		return minutes;
	}

	// ---- AC-P5 ----

	@ParameterizedTest(name = "AC-P5: defaults() 의 minimumStayMinOf({0}) 는 {1}")
	@CsvSource({"TRAIL, 60", "FOOD, 30", "SIGHTSEEING, 30", "EXPERIENCE, 60", "COMMERCIAL, 20", "LODGING, 0"})
	void defaultMinimumsMatchTable(PlaceCategory category, int expected) {
		StayTimePolicy policy = new StayTimePolicy(StayTimeProperties.defaults());

		assertThat(policy.minimumStayMinOf(category)).isEqualTo(expected);
	}

	@Test
	@DisplayName("AC-P5: defaults() 의 접근자 맵은 2.5 표 값 그대로(6키)")
	void defaultsExposeCodeValues() {
		StayTimeProperties properties = StayTimeProperties.defaults();

		assertThat(properties.defaultMinutes()).isEqualTo(codeDefaults());
		assertThat(properties.minimumMinutes()).isEqualTo(codeMinimums());
	}

	@Test
	@DisplayName("AC-P5: FOOD 만 덮어쓰면 FOOD 기본값만 45 이고 나머지·최소값은 코드 기본값")
	void partialOverrideMergesPerKey() {
		StayTimeProperties properties = new StayTimeProperties(Map.of(PlaceCategory.FOOD, 45), null);

		Map<PlaceCategory, Integer> expectedDefaults = codeDefaults();
		expectedDefaults.put(PlaceCategory.FOOD, 45);
		assertThat(properties.defaultMinutes()).isEqualTo(expectedDefaults);
		assertThat(properties.minimumMinutes()).isEqualTo(codeMinimums());
	}

	@Test
	@DisplayName("AC-P5: 접근자 맵은 6키이고 수정하면 UnsupportedOperationException")
	void accessorMapsAreUnmodifiable() {
		StayTimeProperties properties = new StayTimeProperties(Map.of(PlaceCategory.FOOD, 45), null);

		assertThat(properties.defaultMinutes()).hasSize(PlaceCategory.values().length);
		assertThat(properties.minimumMinutes()).hasSize(PlaceCategory.values().length);
		assertThatThrownBy(() -> properties.defaultMinutes().put(PlaceCategory.FOOD, 1))
				.isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> properties.minimumMinutes().put(PlaceCategory.FOOD, 1))
				.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	@DisplayName("AC-P5: 넘긴 원본 맵을 나중에 바꿔도 영향이 없다")
	void sourceMapChangesDoNotLeak() {
		Map<PlaceCategory, Integer> source = new EnumMap<>(PlaceCategory.class);
		source.put(PlaceCategory.FOOD, 45);
		StayTimeProperties properties = new StayTimeProperties(source, null);

		source.put(PlaceCategory.FOOD, 99);
		source.put(PlaceCategory.TRAIL, 10);

		assertThat(properties.defaultMinutes().get(PlaceCategory.FOOD)).isEqualTo(45);
		assertThat(properties.defaultMinutes().get(PlaceCategory.TRAIL)).isEqualTo(120);
	}

	// ---- AC-P6 ----

	@Test
	@DisplayName("AC-P6: 음수 값이면 IllegalArgumentException, 메시지에 카테고리 이름")
	void negativeValueIsRejected() {
		assertThatThrownBy(() -> new StayTimeProperties(Map.of(PlaceCategory.FOOD, -1), null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("FOOD");
	}

	@Test
	@DisplayName("AC-P6: 최소값 음수도 IllegalArgumentException, 메시지에 카테고리 이름")
	void negativeMinimumIsRejected() {
		assertThatThrownBy(() -> new StayTimeProperties(null, Map.of(PlaceCategory.TRAIL, -1)))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("TRAIL");
	}

	@Test
	@DisplayName("AC-P6: 맵 값이 null 이면 IllegalArgumentException, 메시지에 카테고리 이름")
	void nullValueIsRejected() {
		Map<PlaceCategory, Integer> withNull = new HashMap<>();
		withNull.put(PlaceCategory.FOOD, null);

		assertThatThrownBy(() -> new StayTimeProperties(withNull, null))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("FOOD");
	}

	@Test
	@DisplayName("AC-P6: minimum(FOOD=70) > default(60) 이면 IllegalArgumentException, 메시지에 카테고리 이름")
	void minimumAboveDefaultIsRejected() {
		assertThatThrownBy(() -> new StayTimeProperties(null, Map.of(PlaceCategory.FOOD, 70)))
				.isInstanceOf(IllegalArgumentException.class)
				.hasMessageContaining("FOOD");
	}
}
