package com.npjourney.session.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("ConditionExtractRequestDto 단위 테스트 (AC-G12)")
class ConditionExtractRequestDtoTest {

	@Test
	@DisplayName("AC-G12 quickAnswers 가 null 이면 빈 목록이다")
	void nullQuickAnswersBecomeEmpty() {
		ConditionExtractRequestDto dto = new ConditionExtractRequestDto("s", null, null);

		assertThat(dto.quickAnswers()).isNotNull().isEmpty();
	}

	@Test
	@DisplayName("AC-G12 원본 목록을 바꿔도 DTO 는 변하지 않는다(방어적 복사)")
	void defensiveCopy() {
		List<String> source = new ArrayList<>(List.of("PHOTO_FOCUS"));
		ConditionExtractRequestDto dto = new ConditionExtractRequestDto("s", null, source);

		source.add("REST_OFTEN");
		source.set(0, "CHANGED");

		assertThat(dto.quickAnswers()).containsExactly("PHOTO_FOCUS");
	}

	@Test
	@DisplayName("AC-G12 접근자가 돌려준 목록을 수정하면 UnsupportedOperationException")
	void accessorListIsUnmodifiable() {
		ConditionExtractRequestDto dto = new ConditionExtractRequestDto("s", null, List.of("PHOTO_FOCUS"));

		assertThatThrownBy(() -> dto.quickAnswers().add("X")).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> new ConditionExtractRequestDto("s", null, null).quickAnswers().add("X"))
				.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	@DisplayName("AC-G12 null 원소가 있는 목록도 생성된다(400 은 서비스가 판단한다)")
	void nullElementsAreAllowed() {
		List<String> withNull = Arrays.asList("PHOTO_FOCUS", null);

		assertThatCode(() -> new ConditionExtractRequestDto("s", null, withNull)).doesNotThrowAnyException();
		assertThat(new ConditionExtractRequestDto("s", null, withNull).quickAnswers()).containsExactly("PHOTO_FOCUS",
				null);
	}

	@Test
	@DisplayName("AC-G12 toString 에 userText 값이 들어 있지 않고 sessionId 와 칩은 보인다")
	void toStringHidesUserText() {
		String secret = "아주 개인적인 상황 텍스트 SECRET";
		ConditionExtractRequestDto dto = new ConditionExtractRequestDto("session-9", secret, List.of("PHOTO_FOCUS"));

		String text = dto.toString();

		assertThat(text).doesNotContain(secret).contains("session-9").contains("PHOTO_FOCUS");
	}

	@Test
	@DisplayName("AC-G12 userText 가 null 인 toString 도 예외 없이 동작한다")
	void toStringWithNullUserText() {
		assertThatCode(() -> new ConditionExtractRequestDto("s", null, null).toString()).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("userText 는 strip 하지 않고 원문 그대로 보관한다")
	void keepsUserTextRaw() {
		assertThat(new ConditionExtractRequestDto("s", "  가나다 \n", null).userText()).isEqualTo("  가나다 \n");
	}
}
