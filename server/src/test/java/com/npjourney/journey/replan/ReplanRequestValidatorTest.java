package com.npjourney.journey.replan;

import static com.npjourney.journey.replan.ReplanFixtures.MSG_NO_REASON;
import static com.npjourney.journey.replan.ReplanFixtures.MSG_UNAVAILABLE;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.ReplanConfirmRequestDto;
import com.npjourney.journey.dto.ReplanRequestDto;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;

/**
 * 교차 필드 검증(AC-RP-V1·V2·V3·V9). Bean Validation 이 못 잡는 "코드·텍스트 둘 다 없음"·UNAVAILABLE 만 본다.
 * 제안(ReplanRequestDto)과 확정(ReplanConfirmRequestDto)은 같은 6필드·같은 규칙이라 두 DTO 를 같은 케이스로 검증한다.
 */
@DisplayName("ReplanRequestValidator (AC-RP-V1·V2·V3·V9, Spring 없음)")
class ReplanRequestValidatorTest {

	private static final OffsetDateTime CURRENT_TIME = OffsetDateTime.parse("2026-10-17T11:50:00+09:00");
	private static final double LAT = 35.5;
	private static final double LNG = 126.885;

	enum Kind {
		PROPOSE, CONFIRM
	}

	private static ReplanInput validate(Kind kind, List<ReplanReason> codes, String text) {
		return switch (kind) {
			case PROPOSE -> ReplanRequestValidator.validateShape(
					new ReplanRequestDto(codes, null, text, CURRENT_TIME, LAT, LNG));
			case CONFIRM -> ReplanRequestValidator.validateShape(
					new ReplanConfirmRequestDto(codes, null, text, CURRENT_TIME, LAT, LNG));
		};
	}

	private static void assertRejected(Kind kind, List<ReplanReason> codes, String text, String message) {
		assertThatThrownBy(() -> validate(kind, codes, text)).isInstanceOfSatisfying(BusinessException.class,
				error -> {
					assertThat(error.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST);
					assertThat(error.getMessage()).isEqualTo(message);
				});
	}

	// ---- V1 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Kind.class)
	@DisplayName("AC-RP-V1 reasonCodes 만: 명시 코드와 현재 시각·위치가 그대로 담기고 텍스트는 null 이다")
	void codesOnlyIsAccepted(Kind kind) {
		ReplanInput input = validate(kind, List.of(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST), null);

		assertThat(input.explicitCodes()).containsExactly(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST);
		assertThat(input.reasonTextOrNull()).isNull();
		assertThat(input.currentTime().toInstant()).isEqualTo(CURRENT_TIME.toInstant());
		assertThat(input.currentPoint()).isEqualTo(new GeoPointDto(LAT, LNG));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Kind.class)
	@DisplayName("AC-RP-V1 reasonText 만: 코드는 빈 목록이고 텍스트는 trim 된 값이다(null·빈 목록 reasonCodes 모두)")
	void textOnlyIsAccepted(Kind kind) {
		ReplanInput withNull = validate(kind, null, "  다리가 아파서 쉬고 싶어요  ");
		ReplanInput withEmpty = validate(kind, List.of(), "다리가 아파서 쉬고 싶어요");

		assertThat(withNull.explicitCodes()).isEmpty();
		assertThat(withNull.reasonTextOrNull()).isEqualTo("다리가 아파서 쉬고 싶어요");
		assertThat(withEmpty.explicitCodes()).isEmpty();
		assertThat(withEmpty.reasonTextOrNull()).isEqualTo("다리가 아파서 쉬고 싶어요");
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Kind.class)
	@DisplayName("AC-RP-V1 코드와 텍스트를 둘 다 보내면 둘 다 담긴다(텍스트는 이력용 원문)")
	void bothAreKept(Kind kind) {
		ReplanInput input = validate(kind, List.of(ReplanReason.PREFER_TRANSIT), "비가 와서 대중교통으로 이동할래요");

		assertThat(input.explicitCodes()).containsExactly(ReplanReason.PREFER_TRANSIT);
		assertThat(input.reasonTextOrNull()).isEqualTo("비가 와서 대중교통으로 이동할래요");
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Kind.class)
	@DisplayName("AC-RP-V1 코드가 있으면 공백뿐인 텍스트는 없는 것(null)으로 본다")
	void blankTextWithCodesBecomesNull(Kind kind) {
		ReplanInput input = validate(kind, List.of(ReplanReason.DELAY), "   ");

		assertThat(input.explicitCodes()).containsExactly(ReplanReason.DELAY);
		assertThat(input.reasonTextOrNull()).isNull();
	}

	// ---- V2 ----

	static Stream<Arguments> noReasonShapes() {
		return Stream.of(
				Arguments.of("codes null, text null", null, null),
				Arguments.of("codes [], text null", List.of(), null),
				Arguments.of("codes null, text \"\"", null, ""),
				Arguments.of("codes null, text 공백", null, "   "),
				Arguments.of("codes [], text 탭·줄바꿈", List.of(), "\t \n"));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("noReasonShapes")
	@DisplayName("AC-RP-V2 코드·텍스트가 둘 다 없으면 400 INVALID_REQUEST 'reasonCodes 또는 reasonText 중 하나 이상이 필요합니다.'(제안·확정)")
	void noReasonIsRejected(String label, List<ReplanReason> codes, String text) {
		for (Kind kind : Kind.values()) {
			assertRejected(kind, codes, text, MSG_NO_REASON);
		}
	}

	// ---- V3 ----

	static Stream<Arguments> unavailableShapes() {
		return Stream.of(
				Arguments.of("UNAVAILABLE 만", List.of(ReplanReason.UNAVAILABLE), null),
				Arguments.of("다른 코드와 섞임", List.of(ReplanReason.REDUCE_WALK, ReplanReason.UNAVAILABLE), null),
				Arguments.of("텍스트가 함께 있어도", List.of(ReplanReason.UNAVAILABLE), "이 장소는 못 가요"));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("unavailableShapes")
	@DisplayName("AC-RP-V3 명시 코드에 UNAVAILABLE 이 있으면 400 INVALID_REQUEST 'UNAVAILABLE 사유는 아직 지원하지 않습니다.'(제안·확정)")
	void unavailableIsRejected(String label, List<ReplanReason> codes, String text) {
		for (Kind kind : Kind.values()) {
			assertRejected(kind, codes, text, MSG_UNAVAILABLE);
		}
	}

	// ---- V9 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@EnumSource(Kind.class)
	@DisplayName("AC-RP-V9 중복은 제거하고 ReplanReason 선언 순서로 정규화한다([ADD_REST, REDUCE_WALK, ADD_REST] → [REDUCE_WALK, ADD_REST])")
	void codesAreNormalized(Kind kind) {
		ReplanInput messy = validate(kind, Arrays.asList(ReplanReason.ADD_REST, ReplanReason.REDUCE_WALK,
				ReplanReason.ADD_REST), null);
		ReplanInput clean = validate(kind, List.of(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST), null);

		assertThat(messy.explicitCodes()).containsExactly(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST);
		assertThat(messy).isEqualTo(clean);
	}

	@Test
	@DisplayName("AC-RP-V9 모든 허용 코드(5종)를 거꾸로 보내도 선언 순서로 돌려준다")
	void allFiveCodesAreSortedByDeclaration() {
		ReplanInput input = validate(Kind.PROPOSE, List.of(ReplanReason.WEATHER, ReplanReason.DELAY,
				ReplanReason.PREFER_TRANSIT, ReplanReason.ADD_REST, ReplanReason.REDUCE_WALK), null);

		assertThat(input.explicitCodes()).containsExactly(ReplanReason.REDUCE_WALK, ReplanReason.ADD_REST,
				ReplanReason.PREFER_TRANSIT, ReplanReason.DELAY, ReplanReason.WEATHER);
	}

	@Test
	@DisplayName("제안·확정 DTO 는 같은 요청 값에서 같은 ReplanInput 이 된다(AT-02: 같은 입력 → 같은 결과)")
	void proposeAndConfirmProduceSameInput() {
		List<ReplanReason> codes = List.of(ReplanReason.ADD_REST, ReplanReason.WEATHER);

		assertThat(validate(Kind.CONFIRM, codes, "비 와요")).isEqualTo(validate(Kind.PROPOSE, codes, "비 와요"));
	}

	@Test
	@DisplayName("targetItemId 는 형식만 검증하고 읽지 않는다: 값이 있어도 결과가 같다")
	void targetItemIdIsIgnored() {
		ReplanInput withTarget = ReplanRequestValidator.validateShape(new ReplanRequestDto(
				List.of(ReplanReason.REDUCE_WALK), 103L, null, CURRENT_TIME, LAT, LNG));
		ReplanInput without = validate(Kind.PROPOSE, List.of(ReplanReason.REDUCE_WALK), null);

		assertThat(withTarget).isEqualTo(without);
	}
}
