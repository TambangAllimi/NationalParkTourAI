package com.npjourney.session.policy;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.RestLevel;
import java.util.Arrays;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.NullAndEmptySource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("QuickAnswer 단위 테스트 (칩 코드와 의미는 이 enum 한 곳)")
class QuickAnswerTest {

	@Test
	@DisplayName("AC-B1 칩 상수는 정확히 5개다")
	void hasExactlyFiveChips() {
		assertThat(Arrays.stream(QuickAnswer.values()).map(Enum::name)).containsExactlyInAnyOrder("PHOTO_FOCUS",
				"QUIET_SCENERY", "REST_OFTEN", "LUNCH_KOREAN", "SKIP_TODAY");
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(QuickAnswer.class)
	@DisplayName("AC-B1 fromCode: 상수 이름(코드)은 해당 상수를 돌려준다")
	void knownCodesResolve(QuickAnswer chip) {
		assertThat(QuickAnswer.fromCode(chip.name())).contains(chip);
	}

	@ParameterizedTest(name = "[{index}] \"{0}\"")
	@NullAndEmptySource
	@ValueSource(strings = {"UNKNOWN", "photo_focus", "Photo_Focus", " PHOTO_FOCUS", "PHOTO_FOCUS ", "   ", "\t\n",
			"PHOTO-FOCUS", "사진 위주"})
	@DisplayName("AC-B1 fromCode: 모르는 코드·대소문자 다름·앞뒤 공백·빈 값·null 은 Optional.empty()")
	void unknownCodesAreEmpty(String code) {
		Optional<QuickAnswer> result = QuickAnswer.fromCode(code);

		assertThat(result).isEmpty();
	}

	@Test
	@DisplayName("AC-B2 PHOTO_FOCUS 는 travelStyle 태그 \"사진 위주\" 한 가지 효과만 가진다")
	void photoFocusMapping() {
		assertThat(QuickAnswer.PHOTO_FOCUS.travelStyleTag()).contains("사진 위주");
		assertThat(QuickAnswer.PHOTO_FOCUS.restLevel()).isEmpty();
		assertThat(QuickAnswer.PHOTO_FOCUS.foodPref()).isEmpty();
	}

	@Test
	@DisplayName("AC-B2 QUIET_SCENERY 는 travelStyle 태그 \"경치는 한적\" 한 가지 효과만 가진다")
	void quietSceneryMapping() {
		assertThat(QuickAnswer.QUIET_SCENERY.travelStyleTag()).contains("경치는 한적");
		assertThat(QuickAnswer.QUIET_SCENERY.restLevel()).isEmpty();
		assertThat(QuickAnswer.QUIET_SCENERY.foodPref()).isEmpty();
	}

	@Test
	@DisplayName("AC-B2 REST_OFTEN 은 restLevel=OFTEN 한 가지 효과만 가진다")
	void restOftenMapping() {
		assertThat(QuickAnswer.REST_OFTEN.restLevel()).contains(RestLevel.OFTEN);
		assertThat(QuickAnswer.REST_OFTEN.travelStyleTag()).isEmpty();
		assertThat(QuickAnswer.REST_OFTEN.foodPref()).isEmpty();
	}

	@Test
	@DisplayName("AC-B2 LUNCH_KOREAN 은 foodPref=\"한식\" 한 가지 효과만 가진다")
	void lunchKoreanMapping() {
		assertThat(QuickAnswer.LUNCH_KOREAN.foodPref()).contains("한식");
		assertThat(QuickAnswer.LUNCH_KOREAN.travelStyleTag()).isEmpty();
		assertThat(QuickAnswer.LUNCH_KOREAN.restLevel()).isEmpty();
	}

	@Test
	@DisplayName("AC-B2 SKIP_TODAY 는 효과가 없다(세 값 모두 empty)")
	void skipTodayHasNoEffect() {
		assertThat(QuickAnswer.SKIP_TODAY.travelStyleTag()).isEmpty();
		assertThat(QuickAnswer.SKIP_TODAY.restLevel()).isEmpty();
		assertThat(QuickAnswer.SKIP_TODAY.foodPref()).isEmpty();
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(QuickAnswer.class)
	@DisplayName("AC-B2 각 칩은 효과가 한 가지 이하다(SKIP_TODAY 는 0, 나머지는 정확히 1)")
	void eachChipHasAtMostOneEffect(QuickAnswer chip) {
		int effects = (chip.travelStyleTag().isPresent() ? 1 : 0) + (chip.restLevel().isPresent() ? 1 : 0)
				+ (chip.foodPref().isPresent() ? 1 : 0);

		assertThat(effects).isEqualTo(chip == QuickAnswer.SKIP_TODAY ? 0 : 1);
	}
}
