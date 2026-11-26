package com.npjourney.pipeline.fake;

import static com.npjourney.pipeline.support.DtoFixtures.allNullCondition;
import static com.npjourney.pipeline.support.ImmutabilityAssertions.assertUnmodifiable;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

@DisplayName("FakeConditionExtraction")
class FakeConditionExtractionTest {

	private final FakeConditionExtraction extraction = new FakeConditionExtraction();

	@Test
	@DisplayName("AC-E8: 기입력이 비어 있어도 8필드 null 인 DTO 를 돌려준다")
	void extractWithEmptyAlreadyInputReturnsAllNull() {
		ExtractedConditionDto result = extraction.extract("텍스트", allNullCondition());

		assertThat(result).isEqualTo(allNullCondition());
	}

	@Test
	@DisplayName("AC-E8: 빈 문자열과 기입력 null 이어도 예외 없이 8필드 null 인 DTO 를 돌려준다")
	void extractWithBlankTextAndNullAlreadyInputReturnsAllNull() {
		ExtractedConditionDto result = extraction.extract("", null);

		assertThat(result).isEqualTo(allNullCondition());
	}

	@Test
	@DisplayName("AC-E8: 기입력 내용을 보지 않는다 (값이 채워져 있어도 8필드 null)")
	void extractIgnoresAlreadyInputContent() {
		ExtractedConditionDto alreadyInput = new ExtractedConditionDto(
				ParkName.NAEJANGSAN, "가족", DurationType.DAY_TRIP, TransportType.PRIVATE_CAR,
				WalkLevel.EASY, "한식", "여유롭게", RestLevel.OFTEN);

		ExtractedConditionDto result = extraction.extract("내장산에 가고 싶어요", alreadyInput);

		assertThat(result).isEqualTo(allNullCondition());
	}

	@Test
	@DisplayName("AC-E9: interpretReplan 은 빈 목록을 돌려준다")
	void interpretReplanReturnsEmptyList() {
		assertThat(extraction.interpretReplan("다리가 아파요")).isEmpty();
	}

	@Test
	@DisplayName("AC-E9: interpretReplan 이 돌려준 목록은 수정할 수 없다")
	void interpretReplanResultIsUnmodifiable() {
		assertUnmodifiable(extraction.interpretReplan("다리가 아파요"));
	}

	@Test
	@DisplayName("AC-E10: userText 가 null 이면 NullPointerException")
	void nullUserTextIsRejected() {
		assertThatThrownBy(() -> extraction.extract(null, allNullCondition()))
				.isInstanceOf(NullPointerException.class);
	}
}
