package com.npjourney.pipeline.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.NullSource;
import org.junit.jupiter.params.provider.ValueSource;

/** 콤마 토큰화와 태그 정확 일치(AC-G5). Spring 없음. */
@DisplayName("TagTokens 토큰화 · 태그 일치 수")
class TagTokensTest {

	@ParameterizedTest(name = "AC-G5 split(\"{0}\") → []")
	@NullSource
	@ValueSource(strings = {"", "  ", " , ,"})
	@DisplayName("AC-G5 null·공백·빈 토큰뿐이면 빈 목록이다")
	void splitBlank(String raw) {
		assertThat(TagTokens.split(raw)).isEmpty();
	}

	@Test
	@DisplayName("AC-G5 split 은 strip·빈 토큰 제거·중복 제거(첫 등장 순서)를 한다")
	void splitStripsAndDeduplicates() {
		assertThat(TagTokens.split(" 한식 ,가족식당,, 한식")).containsExactly("한식", "가족식당");
	}

	@Test
	@DisplayName("AC-G5 preferenceTokens 는 foodPref 다음 travelStyle 토큰을 순서대로 담은 불변 집합이다")
	void preferenceTokensKeepOrderAndAreImmutable() {
		Set<String> tokens = TagTokens.preferenceTokens("한식", "사진 위주,경치는 한적");

		assertThat(tokens).containsExactly("한식", "사진 위주", "경치는 한적");
		assertThatThrownBy(() -> tokens.add("추가")).isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	@DisplayName("AC-G5 preferenceTokens 는 두 값 사이 중복을 없애고 null 은 빈 것으로 본다")
	void preferenceTokensDeduplicateAndHandleNull() {
		assertThat(TagTokens.preferenceTokens("한식, 카페", "카페")).containsExactly("한식", "카페");
		assertThat(TagTokens.preferenceTokens(null, null)).isEmpty();
	}

	@Test
	@DisplayName("AC-G5 태그 일치는 정확 일치만 센다(부분 문자열은 0)")
	void matchedTagCountIsExactMatch() {
		assertThat(CandidateScorer.matchedTagCount(Set.of("한식"), "한식당, 카페")).isZero();
		assertThat(CandidateScorer.matchedTagCount(Set.of("한식"), " 한식 , 카페")).isEqualTo(1);
	}

	@Test
	@DisplayName("AC-G5 취향이 비었거나 POI tags 가 null 이면 0 이다")
	void matchedTagCountWithEmptyInputs() {
		assertThat(CandidateScorer.matchedTagCount(Set.of(), "한식")).isZero();
		assertThat(CandidateScorer.matchedTagCount(Set.of("한식"), null)).isZero();
	}
}
