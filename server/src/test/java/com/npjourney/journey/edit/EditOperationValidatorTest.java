package com.npjourney.journey.edit;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.enums.EditOperationType;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.JourneyEditOperationDto;
import com.npjourney.journey.dto.JourneyEditRequestDto;
import com.npjourney.journey.dto.JourneyItemAddRequestDto;
import com.npjourney.journey.dto.JourneyItemReorderRequestDto;
import com.npjourney.journey.dto.JourneyItemReplaceRequestDto;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;

/** 연산 형상 검증(AC-ED-V1~V3). 저장 상태를 보지 않는 정적 검증이며 Spring 이 없다. */
@DisplayName("EditOperationValidator.validateShape (AC-ED-V1~V3, Spring 없음)")
class EditOperationValidatorTest {

	private static final String REMOVE_MESSAGE = "REMOVE 연산에는 itemId 만 필요합니다.";
	private static final String REPLACE_MESSAGE = "REPLACE 연산에는 itemId 와 replace 가 필요합니다.";
	private static final String REORDER_MESSAGE = "REORDER 연산에는 reorder 만 필요합니다.";
	private static final String ADD_MESSAGE = "ADD 연산에는 add 만 필요합니다.";
	private static final String DUPLICATE_MESSAGE = "orderedItemIds 에 중복된 itemId 가 있습니다.";

	private static final JourneyItemAddRequestDto ADD = new JourneyItemAddRequestDto(PlaceType.LOCAL_POI, 910_006L, 2);
	private static final JourneyItemReplaceRequestDto REPLACE =
			new JourneyItemReplaceRequestDto(PlaceType.LOCAL_POI, 910_006L);
	private static final JourneyItemReorderRequestDto REORDER =
			new JourneyItemReorderRequestDto(List.of(101L, 103L, 102L));

	private static JourneyEditOperationDto op(EditOperationType type, Long itemId, JourneyItemAddRequestDto add,
			JourneyItemReplaceRequestDto replace, JourneyItemReorderRequestDto reorder) {
		return new JourneyEditOperationDto(type, itemId, add, replace, reorder);
	}

	private static JourneyEditRequestDto request(JourneyEditOperationDto... operations) {
		return new JourneyEditRequestDto(Arrays.asList(operations));
	}

	private static JourneyEditOperationDto validRemove() {
		return op(EditOperationType.REMOVE, 102L, null, null, null);
	}

	// ---- V1 ----

	static Stream<Arguments> validOperations() {
		return Stream.of(
				Arguments.of("REMOVE {itemId}", op(EditOperationType.REMOVE, 102L, null, null, null)),
				Arguments.of("REPLACE {itemId, replace}", op(EditOperationType.REPLACE, 102L, null, REPLACE, null)),
				Arguments.of("REORDER {reorder}", op(EditOperationType.REORDER, null, null, null, REORDER)),
				Arguments.of("ADD {add}", op(EditOperationType.ADD, null, ADD, null, null)),
				Arguments.of("ADD afterSeqNo=0 (맨 앞)", op(EditOperationType.ADD, null,
						new JourneyItemAddRequestDto(PlaceType.PARK_COURSE, 1L, 0), null, null)));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("validOperations")
	@DisplayName("AC-ED-V1 type 별 정상 형상 4종은 예외 없이 통과한다")
	void acceptsValidShapes(String label, JourneyEditOperationDto operation) {
		assertThatCode(() -> EditOperationValidator.validateShape(request(operation))).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("AC-ED-V1 4종을 섞은 요청도 통과한다")
	void acceptsMixedRequest() {
		JourneyEditRequestDto mixed = request(validRemove(),
				op(EditOperationType.REPLACE, 103L, null, REPLACE, null),
				op(EditOperationType.REORDER, null, null, null, REORDER),
				op(EditOperationType.ADD, null, ADD, null, null));

		assertThatCode(() -> EditOperationValidator.validateShape(mixed)).doesNotThrowAnyException();
	}

	// ---- V2 ----

	static Stream<Arguments> missingRequiredFields() {
		return Stream.of(
				Arguments.of("REMOVE: itemId 없음", op(EditOperationType.REMOVE, null, null, null, null),
						REMOVE_MESSAGE),
				Arguments.of("REPLACE: itemId 없음", op(EditOperationType.REPLACE, null, null, REPLACE, null),
						REPLACE_MESSAGE),
				Arguments.of("REPLACE: replace 없음", op(EditOperationType.REPLACE, 102L, null, null, null),
						REPLACE_MESSAGE),
				Arguments.of("REPLACE: replace.placeType 없음", op(EditOperationType.REPLACE, 102L, null,
						new JourneyItemReplaceRequestDto(null, 910_006L), null), REPLACE_MESSAGE),
				Arguments.of("REPLACE: replace.placeRefId 없음", op(EditOperationType.REPLACE, 102L, null,
						new JourneyItemReplaceRequestDto(PlaceType.LOCAL_POI, null), null), REPLACE_MESSAGE),
				Arguments.of("REORDER: reorder 없음", op(EditOperationType.REORDER, null, null, null, null),
						REORDER_MESSAGE),
				Arguments.of("REORDER: orderedItemIds 빈 목록", op(EditOperationType.REORDER, null, null, null,
						new JourneyItemReorderRequestDto(List.of())), REORDER_MESSAGE),
				Arguments.of("REORDER: orderedItemIds 에 null 원소", op(EditOperationType.REORDER, null, null, null,
						new JourneyItemReorderRequestDto(Arrays.asList(101L, null, 103L))), REORDER_MESSAGE),
				Arguments.of("REORDER: orderedItemIds 자체가 null", op(EditOperationType.REORDER, null, null, null,
						new JourneyItemReorderRequestDto(null)), REORDER_MESSAGE),
				Arguments.of("ADD: add 없음", op(EditOperationType.ADD, null, null, null, null), ADD_MESSAGE),
				Arguments.of("ADD: afterSeqNo 없음(null)", op(EditOperationType.ADD, null,
						new JourneyItemAddRequestDto(PlaceType.LOCAL_POI, 910_006L, null), null, null), ADD_MESSAGE),
				Arguments.of("ADD: afterSeqNo 음수", op(EditOperationType.ADD, null,
						new JourneyItemAddRequestDto(PlaceType.LOCAL_POI, 910_006L, -1), null, null), ADD_MESSAGE),
				Arguments.of("ADD: placeRefId 없음", op(EditOperationType.ADD, null,
						new JourneyItemAddRequestDto(PlaceType.LOCAL_POI, null, 1), null, null), ADD_MESSAGE),
				Arguments.of("ADD: placeType 없음", op(EditOperationType.ADD, null,
						new JourneyItemAddRequestDto(null, 910_006L, 1), null, null), ADD_MESSAGE));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("missingRequiredFields")
	@DisplayName("AC-ED-V2 type 별 필수 필드가 없으면 400 INVALID_REQUEST 이고 메시지가 2.7 표와 같다")
	void rejectsMissingRequiredFields(String label, JourneyEditOperationDto operation, String message) {
		assertThatThrownBy(() -> EditOperationValidator.validateShape(request(operation)))
				.isInstanceOfSatisfying(BusinessException.class, error -> {
					assertThat(error.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST);
					assertThat(error.getMessage()).isEqualTo(message);
				});
	}

	@Test
	@DisplayName("AC-ED-V2 orderedItemIds 에 같은 itemId 가 두 번 있으면 400 '중복된 itemId' 메시지다")
	void rejectsDuplicateOrderedItemIds() {
		JourneyEditOperationDto duplicated = op(EditOperationType.REORDER, null, null, null,
				new JourneyItemReorderRequestDto(List.of(101L, 102L, 101L)));

		assertThatThrownBy(() -> EditOperationValidator.validateShape(request(duplicated)))
				.isInstanceOfSatisfying(BusinessException.class, error -> {
					assertThat(error.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST);
					assertThat(error.getMessage()).isEqualTo(DUPLICATE_MESSAGE);
				});
	}

	// ---- V3 ----

	static Stream<Arguments> forbiddenFieldCombinations() {
		return Stream.of(
				Arguments.of("REMOVE + add", op(EditOperationType.REMOVE, 102L, ADD, null, null), REMOVE_MESSAGE),
				Arguments.of("REMOVE + replace", op(EditOperationType.REMOVE, 102L, null, REPLACE, null),
						REMOVE_MESSAGE),
				Arguments.of("REMOVE + reorder", op(EditOperationType.REMOVE, 102L, null, null, REORDER),
						REMOVE_MESSAGE),
				Arguments.of("REPLACE + reorder", op(EditOperationType.REPLACE, 102L, null, REPLACE, REORDER),
						REPLACE_MESSAGE),
				Arguments.of("REPLACE + add", op(EditOperationType.REPLACE, 102L, ADD, REPLACE, null),
						REPLACE_MESSAGE),
				Arguments.of("REORDER + itemId", op(EditOperationType.REORDER, 102L, null, null, REORDER),
						REORDER_MESSAGE),
				Arguments.of("REORDER + add", op(EditOperationType.REORDER, null, ADD, null, REORDER),
						REORDER_MESSAGE),
				Arguments.of("REORDER + replace", op(EditOperationType.REORDER, null, null, REPLACE, REORDER),
						REORDER_MESSAGE),
				Arguments.of("ADD + itemId", op(EditOperationType.ADD, 102L, ADD, null, null), ADD_MESSAGE),
				Arguments.of("ADD + replace", op(EditOperationType.ADD, null, ADD, REPLACE, null), ADD_MESSAGE),
				Arguments.of("ADD + reorder", op(EditOperationType.ADD, null, ADD, null, REORDER), ADD_MESSAGE));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("forbiddenFieldCombinations")
	@DisplayName("AC-ED-V3 type 에 맞지 않는 필드가 함께 있으면 400 INVALID_REQUEST 이고 메시지가 2.7 표와 같다")
	void rejectsForbiddenFieldCombinations(String label, JourneyEditOperationDto operation, String message) {
		assertThatThrownBy(() -> EditOperationValidator.validateShape(request(operation)))
				.isInstanceOfSatisfying(BusinessException.class, error -> {
					assertThat(error.errorCode()).isEqualTo(ErrorCode.INVALID_REQUEST);
					assertThat(error.getMessage()).isEqualTo(message);
				});
	}

	// ---- 순서 ----

	@Test
	@DisplayName("AC-ED-V2·V3 배열 순서대로 검사해 첫 위반을 던진다(뒤의 위반은 보지 않는다)")
	void reportsFirstViolationInArrayOrder() {
		List<JourneyEditOperationDto> operations = new ArrayList<>();
		operations.add(validRemove());
		operations.add(op(EditOperationType.ADD, null, null, null, null));
		operations.add(op(EditOperationType.REMOVE, null, null, null, null));

		assertThatThrownBy(() -> EditOperationValidator.validateShape(new JourneyEditRequestDto(operations)))
				.isInstanceOfSatisfying(BusinessException.class,
						error -> assertThat(error.getMessage()).isEqualTo(ADD_MESSAGE));
	}
}
