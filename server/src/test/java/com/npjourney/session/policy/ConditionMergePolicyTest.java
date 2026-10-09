package com.npjourney.session.policy;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.session.support.ConditionFieldCase;
import java.lang.reflect.RecordComponent;
import java.util.Arrays;
import java.util.List;
import java.util.Set;
import java.util.stream.Collectors;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("ConditionMergePolicy 단위 테스트 (순수 Java, Spring 없음)")
class ConditionMergePolicyTest {

	private static final ExtractedConditionDto EMPTY = ExtractedConditionDto.empty();

	private static ExtractedConditionDto companion(String value) {
		return new ExtractedConditionDto(null, value, null, null, null, null, null, null);
	}

	private static ExtractedConditionDto foodPref(String value) {
		return new ExtractedConditionDto(null, null, null, null, null, value, null, null);
	}

	private static ExtractedConditionDto travelStyle(String value) {
		return new ExtractedConditionDto(null, null, null, null, null, null, value, null);
	}

	// ---- AC-A1

	@Test
	@DisplayName("AC-A1 현재 조건이 비어 있고 추출 8필드가 모두 값이 있으면 applied 가 추출 결과와 같고 충돌이 없다")
	void appliesAllEightFieldsWhenCurrentIsEmpty() {
		ExtractedConditionDto extracted = ConditionFieldCase.allFirst();

		ConditionMergeResult result = ConditionMergePolicy.merge(EMPTY, extracted);

		assertThat(result.applied()).isEqualTo(extracted);
		assertThat(result.conflicts()).isEmpty();
	}

	@Test
	@DisplayName("AC-A1 문자열 필드는 strip 한 값이 applied 에 들어간다")
	void appliedStringsAreStripped() {
		ExtractedConditionDto extracted = new ExtractedConditionDto(null, "  부모님 ", null, null, null, " 한식\t",
				"\n사진 위주 ", null);

		ConditionMergeResult result = ConditionMergePolicy.merge(EMPTY, extracted);

		assertThat(result.applied()).isEqualTo(
				new ExtractedConditionDto(null, "부모님", null, null, null, "한식", "사진 위주", null));
		assertThat(result.conflicts()).isEmpty();
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.session.support.ConditionFieldCase#all")
	@DisplayName("AC-A1·A6 8필드 각각: 현재 비어 있고 추출 값이 있으면 그 필드만 applied")
	void appliesEachFieldWhenCurrentIsEmpty(String name, ConditionFieldCase field) {
		ConditionMergeResult result = ConditionMergePolicy.merge(EMPTY, field.onlyFirst());

		assertThat(result.applied()).isEqualTo(field.onlyFirst());
		assertThat(result.conflicts()).isEmpty();
	}

	// ---- AC-A2 (폼 값 불변)

	@Test
	@DisplayName("AC-A2 현재 foodPref=\"한식\", 추출 foodPref=\"중식\" 이면 applied 는 empty() 이고 충돌 1건")
	void formValueIsNeverApplied() {
		ConditionMergeResult result = ConditionMergePolicy.merge(foodPref("한식"), foodPref("중식"));

		assertThat(result.applied()).isEqualTo(EMPTY);
		assertThat(result.conflicts()).containsExactly(new ConditionConflict("foodPref", "한식", "중식"));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.session.support.ConditionFieldCase#all")
	@DisplayName("AC-A2·A6 8필드 각각: 현재 값이 있고 추출 값이 다르면 applied 에 없고 충돌이다")
	void differentValueIsConflictForEachField(String name, ConditionFieldCase field) {
		ConditionMergeResult result = ConditionMergePolicy.merge(field.onlyFirst(), field.onlySecond());

		assertThat(result.applied()).isEqualTo(EMPTY);
		assertThat(result.conflicts()).containsExactly(new ConditionConflict(field.field(),
				ConditionFieldCase.display(field.first()), ConditionFieldCase.display(field.second())));
	}

	// ---- AC-A3 (같은 값)

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.session.support.ConditionFieldCase#all")
	@DisplayName("AC-A3 8필드 각각: 현재와 추출 값이 같으면 applied 도 충돌도 아니다")
	void sameValueIsNeitherAppliedNorConflict(String name, ConditionFieldCase field) {
		ConditionMergeResult result = ConditionMergePolicy.merge(field.onlyFirst(), field.onlyFirst());

		assertThat(result.applied()).isEqualTo(EMPTY);
		assertThat(result.conflicts()).isEmpty();
	}

	@Test
	@DisplayName("AC-A3 region=NAEJANGSAN 이 같으면 applied.region 은 null 이고 충돌이 없다")
	void sameEnumRegion() {
		ExtractedConditionDto region = new ExtractedConditionDto(ParkName.NAEJANGSAN, null, null, null, null, null,
				null, null);

		ConditionMergeResult result = ConditionMergePolicy.merge(region, region);

		assertThat(result.applied().region()).isNull();
		assertThat(result.conflicts()).isEmpty();
	}

	@ParameterizedTest(name = "[{index}] 현재 \"{0}\" vs 추출 \"{1}\"")
	@CsvSource(delimiter = '|', value = {"한식|' 한식 '", "' 한식'|한식", "한식|'한식\t'"})
	@DisplayName("AC-A3 문자열은 strip 후 같으면 충돌이 아니다")
	void stringsEqualAfterStripAreNotConflict(String current, String extracted) {
		ConditionMergeResult result = ConditionMergePolicy.merge(foodPref(current), foodPref(extracted));

		assertThat(result.applied()).isEqualTo(EMPTY);
		assertThat(result.conflicts()).isEmpty();
	}

	// ---- AC-A4 (필드 독립)

	@Test
	@DisplayName("AC-A4 필드는 서로 독립이다: 채움 1(companion), 충돌 1(durationType), 추출 null(transport)")
	void fieldsAreIndependent() {
		ExtractedConditionDto current = new ExtractedConditionDto(null, null, DurationType.DAY_TRIP,
				TransportType.PRIVATE_CAR, null, null, null, null);
		ExtractedConditionDto extracted = new ExtractedConditionDto(null, "부모님", DurationType.ONE_NIGHT, null, null,
				null, null, null);

		ConditionMergeResult result = ConditionMergePolicy.merge(current, extracted);

		assertThat(result.applied()).isEqualTo(
				new ExtractedConditionDto(null, "부모님", null, null, null, null, null, null));
		assertThat(result.conflicts())
				.containsExactly(new ConditionConflict("durationType", "DAY_TRIP", "ONE_NIGHT"));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.session.support.ConditionFieldCase#all")
	@DisplayName("AC-A4 8필드 각각: 추출 값이 없으면(null) 현재 값이 있든 없든 아무 일도 없다")
	void nullExtractedChangesNothing(String name, ConditionFieldCase field) {
		assertThat(ConditionMergePolicy.merge(field.onlyFirst(), EMPTY))
				.isEqualTo(new ConditionMergeResult(EMPTY, List.of()));
		assertThat(ConditionMergePolicy.merge(EMPTY, EMPTY)).isEqualTo(new ConditionMergeResult(EMPTY, List.of()));
	}

	// ---- AC-A5 (공백 문자열)

	@ParameterizedTest(name = "[{index}] 현재 companion = \"{0}\"")
	@ValueSource(strings = {"", "   ", "\t\n"})
	@DisplayName("AC-A5 현재 문자열이 빈 문자열·공백이면 비어 있는 것으로 보아 추출 값이 applied 가 된다")
	void blankCurrentStringIsEmpty(String blankCurrent) {
		ConditionMergeResult result = ConditionMergePolicy.merge(companion(blankCurrent), companion("부모님"));

		assertThat(result.applied()).isEqualTo(companion("부모님"));
		assertThat(result.conflicts()).isEmpty();
	}

	@ParameterizedTest(name = "[{index}] 추출 companion = \"{0}\"")
	@ValueSource(strings = {"", "  ", "\t"})
	@DisplayName("AC-A5 추출 문자열이 빈 문자열·공백이면 값이 없는 것으로 보아 applied 에도 충돌에도 없다(현재 값이 있어도)")
	void blankExtractedStringIsIgnored(String blankExtracted) {
		assertThat(ConditionMergePolicy.merge(companion("부모님"), companion(blankExtracted)))
				.isEqualTo(new ConditionMergeResult(EMPTY, List.of()));
		assertThat(ConditionMergePolicy.merge(EMPTY, companion(blankExtracted)))
				.isEqualTo(new ConditionMergeResult(EMPTY, List.of()));
		assertThat(ConditionMergePolicy.merge(companion("  "), companion(blankExtracted)))
				.isEqualTo(new ConditionMergeResult(EMPTY, List.of()));
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.session.support.ConditionFieldCase#stringFields")
	@DisplayName("AC-A5 문자열 필드 3개 모두: 현재 공백 + 추출 값 → applied, 현재 값 + 추출 공백 → 무시")
	void blankHandlingForEveryStringField(String name, ConditionFieldCase field) {
		ConditionMergeResult filled = ConditionMergePolicy.merge(field.only().apply("   "), field.onlyFirst());
		ConditionMergeResult ignored = ConditionMergePolicy.merge(field.onlyFirst(), field.only().apply("   "));

		assertThat(filled.applied()).isEqualTo(field.onlyFirst());
		assertThat(filled.conflicts()).isEmpty();
		assertThat(ignored).isEqualTo(new ConditionMergeResult(EMPTY, List.of()));
	}

	// ---- AC-A6 (enum 필드, name() 표현)

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.session.support.ConditionFieldCase#enumFields")
	@DisplayName("AC-A6 enum 5필드: 충돌의 formValue·extractedValue 는 name() 문자열이다")
	void enumConflictUsesConstantNames(String name, ConditionFieldCase field) {
		ConditionConflict conflict = ConditionMergePolicy.merge(field.onlyFirst(), field.onlySecond()).conflicts()
				.get(0);

		assertThat(conflict.formValue()).isEqualTo(((Enum<?>) field.first()).name());
		assertThat(conflict.extractedValue()).isEqualTo(((Enum<?>) field.second()).name());
	}

	@Test
	@DisplayName("AC-A6 maxWalkLevel NORMAL vs HARD 는 \"NORMAL\", \"HARD\" 문자열 충돌")
	void maxWalkLevelConflictNames() {
		ExtractedConditionDto current = new ExtractedConditionDto(null, null, null, null, WalkLevel.NORMAL, null,
				null, null);
		ExtractedConditionDto extracted = new ExtractedConditionDto(null, null, null, null, WalkLevel.HARD, null,
				null, null);

		assertThat(ConditionMergePolicy.merge(current, extracted).conflicts())
				.containsExactly(new ConditionConflict("maxWalkLevel", "NORMAL", "HARD"));
	}

	// ---- AC-A7 (field 이름) · AC-A8 (순서)

	@Test
	@DisplayName("AC-A7·A8 8필드를 모두 충돌시키면 field 가 ExtractedConditionDto 컴포넌트 이름과 선언 순서까지 같다")
	void conflictFieldNamesMatchRecordComponentsInOrder() {
		ConditionMergeResult result = ConditionMergePolicy.merge(ConditionFieldCase.allFirst(),
				ConditionFieldCase.allSecond());

		List<String> componentNames = Arrays.stream(ExtractedConditionDto.class.getRecordComponents())
				.map(RecordComponent::getName).toList();
		assertThat(result.applied()).isEqualTo(EMPTY);
		assertThat(result.conflicts()).extracting(ConditionConflict::field).containsExactlyElementsOf(componentNames);
		Set<String> fieldSet = result.conflicts().stream().map(ConditionConflict::field)
				.collect(Collectors.toSet());
		assertThat(fieldSet).isEqualTo(Set.copyOf(componentNames)).hasSize(8);
		assertThat(componentNames).containsExactly("region", "companion", "durationType", "transport", "maxWalkLevel",
				"foodPref", "travelStyle", "restLevel");
	}

	@Test
	@DisplayName("AC-A8 충돌 일부(restLevel, region, foodPref)만 있어도 선언 순서로 나온다")
	void partialConflictsKeepDeclarationOrder() {
		ExtractedConditionDto current = new ExtractedConditionDto(ParkName.NAEJANGSAN, null, null, null, null, "한식",
				null, RestLevel.BASIC);
		ExtractedConditionDto extracted = new ExtractedConditionDto(ParkName.DEOGYUSAN, null, null, null, null,
				"중식", null, RestLevel.OFTEN);

		assertThat(ConditionMergePolicy.merge(current, extracted).conflicts()).extracting(ConditionConflict::field)
				.containsExactly("region", "foodPref", "restLevel");
	}

	// ---- AC-A9 (null 인자)

	@Test
	@DisplayName("AC-A9 current 가 null 이면 empty() 로 본다")
	void nullCurrentIsTreatedAsEmpty() {
		ExtractedConditionDto extracted = ConditionFieldCase.allFirst();

		assertThat(ConditionMergePolicy.merge(null, extracted)).isEqualTo(ConditionMergePolicy.merge(EMPTY, extracted));
		assertThat(ConditionMergePolicy.merge(null, extracted).applied()).isEqualTo(extracted);
	}

	@Test
	@DisplayName("AC-A9 extracted 가 null 이면 applied 는 empty() 이고 충돌이 없다")
	void nullExtractedMeansNothing() {
		ConditionMergeResult result = ConditionMergePolicy.merge(ConditionFieldCase.allFirst(), null);

		assertThat(result.applied()).isEqualTo(EMPTY);
		assertThat(result.conflicts()).isEmpty();
	}

	@Test
	@DisplayName("AC-A9 둘 다 null 이어도 예외 없이 빈 결과")
	void bothNull() {
		assertThatCode(() -> ConditionMergePolicy.merge(null, null)).doesNotThrowAnyException();
		assertThat(ConditionMergePolicy.merge(null, null)).isEqualTo(new ConditionMergeResult(EMPTY, List.of()));
	}

	// ---- AC-A10 (불변·결정론)

	@Test
	@DisplayName("AC-A10 conflicts 에 add 하면 UnsupportedOperationException")
	void conflictsAreImmutable() {
		ConditionMergeResult result = ConditionMergePolicy.merge(foodPref("한식"), foodPref("중식"));

		assertThatThrownBy(() -> result.conflicts().add(new ConditionConflict("region", "a", "b")))
				.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	@DisplayName("AC-A10 같은 입력을 두 번 넣으면 equals 인 결과가 나오고 입력 DTO 는 변하지 않는다")
	void deterministicAndInputsUntouched() {
		ExtractedConditionDto current = new ExtractedConditionDto(ParkName.NAEJANGSAN, "  부모님 ", null, null, null,
				"한식", null, null);
		ExtractedConditionDto extracted = new ExtractedConditionDto(ParkName.DEOGYUSAN, "친구", DurationType.DAY_TRIP,
				null, null, " 중식 ", "야경", null);
		ExtractedConditionDto currentBefore = new ExtractedConditionDto(ParkName.NAEJANGSAN, "  부모님 ", null, null,
				null, "한식", null, null);
		ExtractedConditionDto extractedBefore = new ExtractedConditionDto(ParkName.DEOGYUSAN, "친구",
				DurationType.DAY_TRIP, null, null, " 중식 ", "야경", null);

		ConditionMergeResult first = ConditionMergePolicy.merge(current, extracted);
		ConditionMergeResult second = ConditionMergePolicy.merge(current, extracted);

		assertThat(first).isEqualTo(second);
		assertThat(current).isEqualTo(currentBefore);
		assertThat(extracted).isEqualTo(extractedBefore);
	}

	@Test
	@DisplayName("AC-A10 ConditionMergeResult 의 applied 가 null 이면 NullPointerException")
	void resultRejectsNullApplied() {
		assertThatThrownBy(() -> new ConditionMergeResult(null, List.of())).isInstanceOf(NullPointerException.class);
	}

	// ---- AC-A11

	@Test
	@DisplayName("AC-A11 travelStyle 은 태그 단위로 합치지 않고 문자열 전체를 비교한다: \"사진 위주\" vs \"사진 위주,야경\" 은 충돌")
	void travelStyleIsComparedAsWholeString() {
		ConditionMergeResult result = ConditionMergePolicy.merge(travelStyle("사진 위주"), travelStyle("사진 위주,야경"));

		assertThat(result.applied()).isEqualTo(EMPTY);
		assertThat(result.conflicts()).containsExactly(new ConditionConflict("travelStyle", "사진 위주", "사진 위주,야경"));
	}

	// ---- 혼합 시나리오 (AC-F5 의 순수 부분)

	@Test
	@DisplayName("AC-F5 혼합: 충돌 필드는 폼 값을 유지하고 비어 있던 필드만 applied 가 된다")
	void mixedConflictAndFill() {
		ExtractedConditionDto current = new ExtractedConditionDto(null, null, null, null, null, "한식", null, null);
		ExtractedConditionDto extracted = new ExtractedConditionDto(null, "부모님", null, null, null, "중식", null,
				RestLevel.OFTEN);

		ConditionMergeResult result = ConditionMergePolicy.merge(current, extracted);

		assertThat(result.applied()).isEqualTo(
				new ExtractedConditionDto(null, "부모님", null, null, null, null, null, RestLevel.OFTEN));
		assertThat(result.conflicts()).containsExactly(new ConditionConflict("foodPref", "한식", "중식"));
	}
}
