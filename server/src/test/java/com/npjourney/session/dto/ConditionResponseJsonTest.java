package com.npjourney.session.dto;

import static com.npjourney.session.support.ConditionFixtures.REFINE_CONTRACT;
import static com.npjourney.session.support.ConditionFixtures.PREFILL_CONTRACT;
import static com.npjourney.session.support.ConditionFixtures.responseOf;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.user.dto.UserProfileResponseDto;
import java.lang.reflect.RecordComponent;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.Set;
import java.util.TreeSet;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.json.JsonMapper;

/**
 * 응답 DTO 의 JSON 직렬화(JsonMapper). 스프링 컨텍스트 없이 Jackson 3 의 @JsonUnwrapped·@JsonFormat 동작을 확인한다.
 * 실제 HTTP 메시지 컨버터를 거친 결과는 컨트롤러 슬라이스·통합 테스트가 다시 확인한다.
 */
@DisplayName("SES-02·USR 응답 DTO JSON 직렬화 (AC-L6·L8)")
class ConditionResponseJsonTest {

	private static final JsonMapper MAPPER = JsonMapper.builder().build();

	private static JsonNode json(Object value) {
		return MAPPER.readTree(MAPPER.writeValueAsString(value));
	}

	private static Set<String> components(Class<? extends Record> type) {
		return Arrays.stream(type.getRecordComponents()).map(RecordComponent::getName)
				.collect(Collectors.toCollection(TreeSet::new));
	}

	@Test
	@DisplayName("AC-L6 ConditionExtractResponseDto 는 평면 18키이고 중첩 키(condition)가 없다")
	void extractResponseIsFlatEighteenKeys() {
		JsonNode node = json(new ConditionExtractResponseDto(responseOf("사진 위주", RestLevel.OFTEN), false));

		assertThat(ApiJson.keys(node)).hasSize(18).isEqualTo(ApiJson.contractKeys(REFINE_CONTRACT,
				"/responses/200/data"));
		assertThat(node.has("condition")).isFalse();
		assertThat(ApiJson.keys(node)).containsAll(components(SessionConditionResponseDto.class))
				.contains("extractionFailed");
	}

	@Test
	@DisplayName("AC-L6 availableTimeStart·End 는 HH:mm 형식을 유지한다")
	void keepsHourMinuteFormat() {
		JsonNode node = json(new ConditionExtractResponseDto(responseOf("사진 위주", RestLevel.OFTEN), false));

		assertThat(node.get("availableTimeStart").stringValue()).isEqualTo("08:00");
		assertThat(node.get("availableTimeEnd").stringValue()).isEqualTo("18:00");
	}

	@Test
	@DisplayName("AC-L6 null 값은 null 키로 존재하고 extractionFailed 는 JSON boolean 이다")
	void nullKeysExistAndFlagIsBoolean() {
		JsonNode failed = json(new ConditionExtractResponseDto(responseOf(null, null), true));
		JsonNode ok = json(new ConditionExtractResponseDto(responseOf("사진 위주", null), false));

		assertThat(failed.has("travelStyle")).isTrue();
		assertThat(failed.get("travelStyle").isNull()).isTrue();
		assertThat(failed.has("restLevel")).isTrue();
		assertThat(failed.get("restLevel").isNull()).isTrue();
		assertThat(failed.get("extractionFailed").isBoolean()).isTrue();
		assertThat(failed.get("extractionFailed").booleanValue()).isTrue();
		assertThat(ok.get("extractionFailed").isBoolean()).isTrue();
		assertThat(ok.get("extractionFailed").booleanValue()).isFalse();
	}

	@Test
	@DisplayName("AC-L2·L3 직렬화 결과가 계약 /responses/200/data 와 값까지 같다(날짜 YYYY-MM-DD, enum 상수)")
	void matchesContractData() {
		JsonNode node = json(new ConditionExtractResponseDto(responseOf("사진 위주", RestLevel.OFTEN), false));

		assertThat(node).isEqualTo(ApiJson.contract(REFINE_CONTRACT).at("/responses/200/data"));
	}

	@Test
	@DisplayName("AC-L7 SessionConditionResponseDto 는 여전히 17키다")
	void sessionResponseStaysSeventeenKeys() {
		JsonNode node = json(responseOf("사진 위주", null));

		assertThat(ApiJson.keys(node)).hasSize(17).doesNotContain("extractionFailed");
		assertThat(components(SessionConditionResponseDto.class)).hasSize(17);
	}

	@Test
	@DisplayName("AC-L8 UserProfileResponseDto 직렬화 키는 정확히 7개다(null 도 키로 존재)")
	void profileResponseHasSevenKeys() {
		JsonNode full = json(new UserProfileResponseDto("u", StaminaLevel.LIGHT, "힐링", "한식",
				TransportType.PRIVATE_CAR, "역사", OffsetDateTime.parse("2026-10-09T10:30:00+09:00")));
		JsonNode empty = json(new UserProfileResponseDto(null, null, null, null, null, null, null));

		assertThat(ApiJson.keys(full)).containsExactly("foodPref", "interests", "mobilityPref", "staminaLevel",
				"travelStyle", "updatedAt", "userId");
		assertThat(ApiJson.keys(empty)).isEqualTo(ApiJson.keys(full));
		assertThat(empty.properties()).allSatisfy(entry -> assertThat(entry.getValue().isNull()).isTrue());
		assertThat(full.get("staminaLevel").stringValue()).isEqualTo("LIGHT");
		assertThat(full.get("mobilityPref").stringValue()).isEqualTo("PRIVATE_CAR");
		assertThat(OffsetDateTime.parse(full.get("updatedAt").stringValue()).toInstant())
				.isEqualTo(OffsetDateTime.parse("2026-10-09T10:30:00+09:00").toInstant());
	}

	@Test
	@DisplayName("AC-L8 SessionPrefillResponseDto 는 profile·lastSession 두 키이며 lastSession 이 null 이어도 키가 있다")
	void prefillResponseHasTwoKeys() {
		JsonNode firstVisit = json(new SessionPrefillResponseDto(
				new UserProfileResponseDto(null, null, null, null, null, null, null), null));
		JsonNode returning = json(new SessionPrefillResponseDto(
				new UserProfileResponseDto("u", null, null, null, null, null, null), responseOf("사진 위주", null)));

		assertThat(ApiJson.keys(firstVisit)).containsExactly("lastSession", "profile");
		assertThat(firstVisit.get("lastSession").isNull()).isTrue();
		assertThat(firstVisit).isEqualTo(ApiJson.contract(PREFILL_CONTRACT).at("/responses/200FirstVisit/data"));
		assertThat(ApiJson.keys(returning)).containsExactly("lastSession", "profile");
		assertThat(ApiJson.keys(returning.get("profile"))).hasSize(7);
		assertThat(ApiJson.keys(returning.get("lastSession"))).hasSize(17);
	}
}
