package com.npjourney.pipeline.search;

import static org.assertj.core.api.Assertions.assertThat;

import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 동반자 매칭 표(AC-C1). Spring 없음. */
@DisplayName("CompanionMatcher 동반자 적합 판정")
class CompanionMatcherTest {

	static Stream<Arguments> matchTable() {
		return Stream.of(
				Arguments.of(null, "단체", true),
				Arguments.of("", "단체", true),
				Arguments.of("  ", "단체", true),
				Arguments.of("유아", null, true),
				Arguments.of("유아", "", true),
				Arguments.of("유아", "고령자, 유아, 단체", true),
				Arguments.of(" 유아 ", "고령자,유아", true),
				Arguments.of("부모님", "고령자, 단체", true),
				Arguments.of("유아가족", "유아", true),
				Arguments.of("커플", "고령자, 유아", false),
				Arguments.of("유아", "유아동반", false),
				Arguments.of("부모님", "부모님", true));
	}

	@ParameterizedTest(name = "AC-C1 companion=[{0}], suitableFor=[{1}] → {2}")
	@MethodSource("matchTable")
	@DisplayName("AC-C1 동반자 매칭 표")
	void matches(String companion, String suitableFor, boolean expected) {
		assertThat(CompanionMatcher.matches(companion, suitableFor)).isEqualTo(expected);
	}

	static Stream<Arguments> labelTable() {
		return Stream.of(
				Arguments.of("혼자", "개인"),
				Arguments.of(" 혼자 ", "개인"),
				Arguments.of("부모님", "부모님"),
				Arguments.of("친구", "친구"));
	}

	@ParameterizedTest(name = "동반자 [{0}] → 장소 라벨 [{1}]")
	@MethodSource("labelTable")
	void labelOfCompanion(String companion, String label) {
		assertThat(CompanionMatcher.labelOf(companion)).contains(label);
	}

	@ParameterizedTest
	@NullSource
	@ValueSource(strings = {"", "  "})
	void noLabelWithoutCompanion(String companion) {
		assertThat(CompanionMatcher.labelOf(companion)).isEmpty();
	}
}
