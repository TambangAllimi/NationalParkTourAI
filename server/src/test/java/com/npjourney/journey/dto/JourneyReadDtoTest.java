package com.npjourney.journey.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ParkName;
import jakarta.validation.ConstraintViolation;
import jakarta.validation.Validation;
import jakarta.validation.Validator;
import java.lang.reflect.RecordComponent;
import java.time.LocalDate;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.TreeSet;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/** JRN-03~05 의 새 DTO: 검증 경계(메시지 포함), 역직렬화, 응답 키 집합(AC-JR-S3, M2, M4, C3). dto 는 JaCoCo 제외라 직접 보호한다. */
@DisplayName("journey-read 새 DTO (Spring 없음, Bean Validation·Jackson)")
class JourneyReadDtoTest {

	private static final Validator VALIDATOR = Validation.buildDefaultValidatorFactory().getValidator();
	private static final JsonMapper MAPPER = JsonMapper.builder().build();
	private static final String STATUS_REQUIRED_MESSAGE = "필수 입력입니다.";
	private static final String MEMO_TOO_LONG_MESSAGE = "메모는 500자 이하여야 합니다.";

	private static Set<ConstraintViolation<Object>> validate(Object dto) {
		return VALIDATOR.validate(dto);
	}

	// ---- JourneyStatusUpdateRequestDto ----

	@Test
	@DisplayName("AC-JR-S3 status 가 null 이면 status 필드 위반 1건, 메시지는 '필수 입력입니다.'")
	void statusNullIsRejectedWithFixedMessage() {
		Set<ConstraintViolation<Object>> violations = validate(new JourneyStatusUpdateRequestDto(null));

		assertThat(violations).hasSize(1);
		ConstraintViolation<Object> violation = violations.iterator().next();
		assertThat(violation.getPropertyPath().toString()).isEqualTo("status");
		assertThat(violation.getMessage()).isEqualTo(STATUS_REQUIRED_MESSAGE);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"PLANNING", "IN_PROGRESS", "COMPLETED"})
	@DisplayName("AC-JR-S1 status 3값은 역직렬화되고 검증을 통과한다")
	void statusAcceptsEnumNames(String name) {
		JourneyStatusUpdateRequestDto dto = MAPPER.readValue("{\"status\":\"" + name + "\"}",
				JourneyStatusUpdateRequestDto.class);

		assertThat(dto.status()).isEqualTo(JourneyStatus.valueOf(name));
		assertThat(validate(dto)).isEmpty();
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"DONE", "진행중", "planning", "in_progress"})
	@DisplayName("AC-JR-S3 허용값 밖 문자열은 역직렬화에 실패한다(→ 400)")
	void statusRejectsUnknownNames(String value) {
		assertThatThrownBy(() -> MAPPER.readValue("{\"status\":\"" + value + "\"}", JourneyStatusUpdateRequestDto.class))
				.isInstanceOf(JacksonException.class);
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(strings = {"{}", "{\"status\":null}"})
	@DisplayName("AC-JR-S3 키 없음·null 은 역직렬화 후 검증에서 status 위반이 된다")
	void missingStatusFailsValidation(String json) {
		JourneyStatusUpdateRequestDto dto = MAPPER.readValue(json, JourneyStatusUpdateRequestDto.class);

		assertThat(dto.status()).isNull();
		assertThat(validate(dto)).extracting(violation -> violation.getPropertyPath().toString())
				.containsExactly("status");
	}

	// ---- JourneyMemoUpdateRequestDto ----

	@Test
	@DisplayName("AC-JR-M2 한글 500자는 통과하고 501자는 memo 위반 1건(메시지 '메모는 500자 이하여야 합니다.')")
	void memoLengthBoundary() {
		assertThat(validate(new JourneyMemoUpdateRequestDto("가".repeat(500)))).isEmpty();

		Set<ConstraintViolation<Object>> violations = validate(new JourneyMemoUpdateRequestDto("가".repeat(501)));

		assertThat(violations).hasSize(1);
		ConstraintViolation<Object> violation = violations.iterator().next();
		assertThat(violation.getPropertyPath().toString()).isEqualTo("memo");
		assertThat(violation.getMessage()).isEqualTo(MEMO_TOO_LONG_MESSAGE);
	}

	@Test
	@DisplayName("AC-JR-M4 이모지 250개(UTF-16 500단위)는 통과하고 251개(502단위)는 거부된다")
	void memoLengthIsUtf16Based() {
		String emoji = "😀";
		assertThat(emoji.length()).isEqualTo(2);

		assertThat(validate(new JourneyMemoUpdateRequestDto(emoji.repeat(250)))).isEmpty();
		assertThat(validate(new JourneyMemoUpdateRequestDto(emoji.repeat(251)))).hasSize(1);
	}

	@ParameterizedTest(name = "[{index}] 통과")
	@ValueSource(strings = {"", " ", "오늘 단풍이 좋았다", "줄\n바꿈 <script>x</script>"})
	@DisplayName("AC-JR-M3 빈 문자열·공백·줄바꿈·HTML 문자는 길이 안이면 통과한다")
	void memoAcceptsOrdinaryValues(String memo) {
		assertThat(validate(new JourneyMemoUpdateRequestDto(memo))).isEmpty();
	}

	@Test
	@DisplayName("AC-JR-M3 memo=null(메모 지우기)은 허용되고, 키가 없는 본문 {} 도 memo=null 로 통과한다")
	void memoNullIsAllowed() {
		assertThat(validate(new JourneyMemoUpdateRequestDto(null))).isEmpty();

		JourneyMemoUpdateRequestDto fromEmptyObject = MAPPER.readValue("{}", JourneyMemoUpdateRequestDto.class);
		assertThat(fromEmptyObject.memo()).isNull();
		assertThat(validate(fromEmptyObject)).isEmpty();
	}

	@Test
	@DisplayName("AC-JR-M5 memo 가 객체면 역직렬화에 실패한다(→ 400)")
	void memoObjectIsRejected() {
		assertThatThrownBy(() -> MAPPER.readValue("{\"memo\":{\"a\":1}}", JourneyMemoUpdateRequestDto.class))
				.isInstanceOf(JacksonException.class);
	}

	// ---- JourneySummaryResponseDto ----

	@Test
	@DisplayName("AC-JR-C3·L1 요약 DTO 의 구성요소는 정확히 journeyId,title,region,status,startDate,itemCount 6개다")
	void summaryHasSixComponents() {
		assertThat(Arrays.stream(JourneySummaryResponseDto.class.getRecordComponents()).map(RecordComponent::getName))
				.containsExactly("journeyId", "title", "region", "status", "startDate", "itemCount");
	}

	@Test
	@DisplayName("AC-JR-C3·L1 요약 DTO JSON 은 6키이고 itemCount 는 숫자, null 값 키도 생략되지 않는다")
	void summaryJsonKeys() {
		JourneySummaryResponseDto dto = new JourneySummaryResponseDto(UUID.randomUUID(), null, ParkName.NAEJANGSAN,
				JourneyStatus.IN_PROGRESS, LocalDate.of(2026, 10, 17), 0);

		JsonNode json = MAPPER.valueToTree(dto);

		assertThat(ApiJson.keys(json)).isEqualTo(new TreeSet<>(
				List.of("journeyId", "title", "region", "status", "startDate", "itemCount")));
		assertThat(json.get("title").isNull()).isTrue();
		assertThat(json.get("itemCount").isNumber()).isTrue();
		assertThat(json.get("itemCount").intValue()).isZero();
		assertThat(json.get("status").stringValue()).isEqualTo("IN_PROGRESS");
		assertThat(json.get("region").stringValue()).isEqualTo("NAEJANGSAN");
	}

	@Test
	@DisplayName("AC-JR-S5 요약 DTO 에는 items·createdAt 키가 없다")
	void summaryHasNoDetailKeys() {
		JsonNode json = MAPPER.valueToTree(new JourneySummaryResponseDto(UUID.randomUUID(), "제목",
				ParkName.NAEJANGSAN, JourneyStatus.PLANNING, LocalDate.of(2026, 10, 17), 3));

		assertThat(json.has("items")).isFalse();
		assertThat(json.has("createdAt")).isFalse();
		assertThat(json.has("updatedAt")).isFalse();
	}
}
