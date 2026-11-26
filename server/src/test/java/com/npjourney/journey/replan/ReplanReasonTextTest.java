package com.npjourney.journey.replan;

import static com.npjourney.journey.replan.ReplanFixtures.TEXT_ADD_REST;
import static com.npjourney.journey.replan.ReplanFixtures.TEXT_DELAY;
import static com.npjourney.journey.replan.ReplanFixtures.TEXT_PREFER_TRANSIT;
import static com.npjourney.journey.replan.ReplanFixtures.TEXT_REDUCE_WALK;
import static com.npjourney.journey.replan.ReplanFixtures.TEXT_WEATHER;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.enums.ReplanReason;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** AC-RP-I8: 변경 이유 문장(LLM 미호출)은 코드값 템플릿이고 선언 순서로 공백 한 칸씩 이어 붙인다. */
@DisplayName("ReplanReasonText (AC-RP-I8, Spring 없음)")
class ReplanReasonTextTest {

	static Stream<Arguments> singleCodes() {
		return Stream.of(
				Arguments.of(ReplanReason.REDUCE_WALK, TEXT_REDUCE_WALK),
				Arguments.of(ReplanReason.ADD_REST, TEXT_ADD_REST),
				Arguments.of(ReplanReason.PREFER_TRANSIT, TEXT_PREFER_TRANSIT),
				Arguments.of(ReplanReason.DELAY, TEXT_DELAY),
				Arguments.of(ReplanReason.WEATHER, TEXT_WEATHER));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("singleCodes")
	@DisplayName("AC-RP-I8 코드 하나는 Handoff 2.10 의 문장과 정확히 같다")
	void singleCodeUsesTemplateSentence(ReplanReason code, String expected) {
		assertThat(ReplanReasonText.of(List.of(code))).isEqualTo(expected);
	}

	@Test
	@DisplayName("AC-RP-I8 여러 코드는 선언 순서(REDUCE_WALK, ADD_REST, PREFER_TRANSIT, DELAY, WEATHER)대로 공백 한 칸으로 잇는다")
	void multipleCodesAreJoinedWithSingleSpace() {
		String all = ReplanReasonText.of(List.of(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST,
				ReplanReason.PREFER_TRANSIT, ReplanReason.DELAY, ReplanReason.WEATHER));

		assertThat(all).isEqualTo(String.join(" ", TEXT_REDUCE_WALK, TEXT_ADD_REST, TEXT_PREFER_TRANSIT, TEXT_DELAY,
				TEXT_WEATHER));
		assertThat(ReplanReasonText.of(List.of(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST)))
				.isEqualTo(TEXT_REDUCE_WALK + " " + TEXT_ADD_REST);
	}

	@Test
	@DisplayName("AC-RP-I8 빈 목록은 빈 문자열이고 같은 입력은 같은 결과다")
	void emptyListGivesEmptyString() {
		assertThat(ReplanReasonText.of(List.of())).isEmpty();
		assertThat(ReplanReasonText.of(List.of(ReplanReason.WEATHER)))
				.isEqualTo(ReplanReasonText.of(List.of(ReplanReason.WEATHER)));
	}
}
