package com.npjourney.journey.edit;

import static com.npjourney.journey.integration.EditFixtures.spot;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.EditOperationType;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.JourneyEditOperationDto;
import com.npjourney.journey.dto.JourneyItemAddRequestDto;
import com.npjourney.journey.dto.JourneyItemReorderRequestDto;
import com.npjourney.journey.dto.JourneyItemReplaceRequestDto;
import com.npjourney.journey.edit.WorkingItem.Kind;
import com.npjourney.journey.integration.EditFixtures;
import com.npjourney.journey.integration.EditFixtures.EditScenario;
import com.npjourney.journey.integration.EditFixtures.Spot;
import com.npjourney.journey.integration.ScriptablePlaceResolver;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * EditOperationApplier(AC-ED-O1~O10·O14, C1·C3·C4·C6 의 규칙 부분). 작업 목록만 다루는 순수 함수라 Spring·DB·포트가 없다.
 * 시나리오: 항목 5개(key 101~105, 장소 1~5), 장소 6~9 가 ADD·REPLACE 대상이다. 시각 재배정은 EditPlannerTest 가 본다.
 */
@DisplayName("EditOperationApplier (AC-ED-O·C 규칙, Spring 없음)")
class EditOperationApplierTest {

	private static final String COMPLETED_MESSAGE = "완료한 항목은 삭제·교체·순서 변경할 수 없습니다.";
	private static final String BEFORE_COMPLETED_MESSAGE = "완료한 항목보다 앞선 구간은 변경할 수 없습니다.";
	private static final String ADD_BEFORE_COMPLETED_MESSAGE = "완료한 항목보다 앞에는 장소를 추가할 수 없습니다.";
	private static final String RANGE_MESSAGE = "afterSeqNo 는 0 이상 현재 항목 수 이하여야 합니다.";
	private static final String DUPLICATE_PLACE_MESSAGE = "이미 일정에 있는 장소입니다.";
	private static final String PERMUTATION_MESSAGE = "순서 변경에는 모든 항목의 itemId 를 한 번씩 보내야 합니다.";
	private static final String REORDER_AFTER_ADD_MESSAGE = "새로 추가한 항목이 있으면 순서를 변경할 수 없습니다. 순서 변경 연산을 먼저 보내세요.";

	private final ScriptablePlaceResolver resolver = ScriptablePlaceResolver.withSpots();
	private final PlaceLookup lookup = resolver::resolve;

	// ---- 도우미 ----

	private static List<WorkingItem> fiveItems() {
		return EditFixtures.scenario().build().working();
	}

	private static JourneyEditOperationDto remove(long itemId) {
		return new JourneyEditOperationDto(EditOperationType.REMOVE, itemId, null, null, null);
	}

	private static JourneyEditOperationDto replace(long itemId, Spot with) {
		return new JourneyEditOperationDto(EditOperationType.REPLACE, itemId, null,
				new JourneyItemReplaceRequestDto(with.placeType(), with.placeRefId()), null);
	}

	private static JourneyEditOperationDto reorder(Long... ids) {
		return new JourneyEditOperationDto(EditOperationType.REORDER, null, null, null,
				new JourneyItemReorderRequestDto(Arrays.asList(ids)));
	}

	private static JourneyEditOperationDto add(Spot spot, int afterSeqNo) {
		return new JourneyEditOperationDto(EditOperationType.ADD, null,
				new JourneyItemAddRequestDto(spot.placeType(), spot.placeRefId(), afterSeqNo), null, null);
	}

	private List<WorkingItem> applyAll(List<WorkingItem> start, int frozen, JourneyEditOperationDto... operations) {
		List<WorkingItem> current = start;
		for (JourneyEditOperationDto operation : operations) {
			current = EditOperationApplier.apply(current, frozen, operation, lookup);
		}
		return current;
	}

	private static List<Long> keysOf(List<WorkingItem> items) {
		return items.stream().map(WorkingItem::key).toList();
	}

	private static List<Long> placeRefIdsOf(List<WorkingItem> items) {
		return items.stream().map(WorkingItem::placeRefId).toList();
	}

	private static void assertRejected(Runnable action, ErrorCode code, String message) {
		assertThatThrownBy(action::run).isInstanceOfSatisfying(BusinessException.class, error -> {
			assertThat(error.errorCode()).isEqualTo(code);
			if (message != null) {
				assertThat(error.getMessage()).isEqualTo(message);
			}
		});
	}

	// ---- O1 ----

	@Test
	@DisplayName("AC-ED-O1 REMOVE: 키가 일치하는 항목만 빠지고 나머지 순서·값은 그대로이며 입력 목록은 바뀌지 않는다")
	void removeDropsOnlyTheMatchingItem() {
		List<WorkingItem> before = fiveItems();
		List<WorkingItem> snapshot = new ArrayList<>(before);

		List<WorkingItem> after = EditOperationApplier.apply(before, 0, remove(103L), lookup);

		assertThat(keysOf(after)).containsExactly(101L, 102L, 104L, 105L);
		assertThat(after).containsExactly(before.get(0), before.get(1), before.get(3), before.get(4));
		assertThat(before).as("입력 목록은 수정하지 않는다").isEqualTo(snapshot);
		assertThat(after).isNotSameAs(before);
	}

	@Test
	@DisplayName("AC-ED-O1 첫 항목·마지막 항목도 REMOVE 된다(O13 의 목록 부분)")
	void removeFirstAndLast() {
		assertThat(keysOf(EditOperationApplier.apply(fiveItems(), 0, remove(101L), lookup)))
				.containsExactly(102L, 103L, 104L, 105L);
		assertThat(keysOf(EditOperationApplier.apply(fiveItems(), 0, remove(105L), lookup)))
				.containsExactly(101L, 102L, 103L, 104L);
	}

	// ---- O2 / O14 ----

	@Test
	@DisplayName("AC-ED-O2 REPLACE: 같은 위치에 새 장소(REPLACED, 키 유지, EDIT, 미완료, 이유 null), 이름·좌표·출처는 PlaceResolver 스냅샷")
	void replaceKeepsPositionAndKey() {
		List<WorkingItem> before = fiveItems();

		List<WorkingItem> after = EditOperationApplier.apply(before, 0, replace(102L, spot(6)), lookup);

		assertThat(after).hasSize(5);
		WorkingItem replaced = after.get(1);
		assertThat(replaced.kind()).isEqualTo(Kind.REPLACED);
		assertThat(replaced.key()).isEqualTo(102L);
		assertThat(replaced.placeType()).isEqualTo(spot(6).placeType());
		assertThat(replaced.placeRefId()).isEqualTo(spot(6).placeRefId());
		assertThat(replaced.placeName()).isEqualTo(spot(6).name());
		assertThat(replaced.category()).isEqualTo(spot(6).category());
		assertThat(replaced.point()).isEqualTo(spot(6).point());
		assertThat(replaced.source()).isEqualTo(spot(6).source());
		assertThat(replaced.addedVia()).isEqualTo(AddedVia.EDIT);
		assertThat(replaced.completed()).isFalse();
		assertThat(replaced.recommendReason()).isNull();
		assertThat(after.get(0)).isEqualTo(before.get(0));
		assertThat(after.subList(2, 5)).isEqualTo(before.subList(2, 5));
		assertThat(resolver.calls()).extracting(ScriptablePlaceResolver.Call::placeRefId)
				.containsOnly(spot(6).placeRefId());
	}

	@Test
	@DisplayName("AC-ED-O14 카테고리가 달라도 REPLACE 는 허용된다(FOOD 자리에 SIGHTSEEING)")
	void replaceAllowsDifferentCategory() {
		List<WorkingItem> after = EditOperationApplier.apply(fiveItems(), 0, replace(102L, spot(6)), lookup);

		assertThat(fiveItems().get(1).category()).isNotEqualTo(after.get(1).category());
		assertThat(after.get(1).category()).isEqualTo(spot(6).category());
	}

	// ---- O3 ----

	@Test
	@DisplayName("AC-ED-O3 REORDER: orderedItemIds 순서 그대로 배열하고 모든 항목이 키·값을 유지한다(재정렬 없음)")
	void reorderFollowsGivenOrder() {
		List<WorkingItem> before = fiveItems();

		List<WorkingItem> swapped = EditOperationApplier.apply(before, 0,
				reorder(101L, 102L, 104L, 103L, 105L), lookup);
		List<WorkingItem> reversed = EditOperationApplier.apply(before, 0,
				reorder(105L, 104L, 103L, 102L, 101L), lookup);

		assertThat(keysOf(swapped)).containsExactly(101L, 102L, 104L, 103L, 105L);
		assertThat(keysOf(reversed)).containsExactly(105L, 104L, 103L, 102L, 101L);
		assertThat(swapped).containsExactlyInAnyOrderElementsOf(before);
	}

	@Test
	@DisplayName("AC-ED-O3 REPLACED 로 바뀐 자리도 키로 재배열된다(REPLACE 후 REORDER)")
	void reorderMovesReplacedItemByKey() {
		List<WorkingItem> after = applyAll(fiveItems(), 0, replace(102L, spot(6)),
				reorder(102L, 101L, 103L, 104L, 105L));

		assertThat(keysOf(after)).containsExactly(102L, 101L, 103L, 104L, 105L);
		assertThat(after.get(0).kind()).isEqualTo(Kind.REPLACED);
		assertThat(after.get(0).placeRefId()).isEqualTo(spot(6).placeRefId());
	}

	// ---- O4 ----

	@Test
	@DisplayName("AC-ED-O4 ADD: afterSeqNo=0 은 맨 앞, 중간은 그 번호 뒤, =n 은 맨 뒤이고 새 항목은 ADDED·키 없음·LOCAL_ADD 다")
	void addInsertsAfterGivenSeqNo() {
		List<WorkingItem> before = fiveItems();

		List<WorkingItem> atFront = EditOperationApplier.apply(before, 0, add(spot(6), 0), lookup);
		List<WorkingItem> inMiddle = EditOperationApplier.apply(before, 0, add(spot(6), 2), lookup);
		List<WorkingItem> atEnd = EditOperationApplier.apply(before, 0, add(spot(6), 5), lookup);

		assertThat(placeRefIdsOf(atFront).get(0)).isEqualTo(spot(6).placeRefId());
		assertThat(placeRefIdsOf(inMiddle).get(2)).isEqualTo(spot(6).placeRefId());
		assertThat(placeRefIdsOf(atEnd).get(5)).isEqualTo(spot(6).placeRefId());
		assertThat(atFront).hasSize(6);
		assertThat(keysOf(inMiddle)).containsExactly(101L, 102L, null, 103L, 104L, 105L);
		WorkingItem added = inMiddle.get(2);
		assertThat(added.kind()).isEqualTo(Kind.ADDED);
		assertThat(added.key()).isNull();
		assertThat(added.addedVia()).isEqualTo(AddedVia.LOCAL_ADD);
		assertThat(added.completed()).isFalse();
		assertThat(added.recommendReason()).isNull();
		assertThat(added.placeName()).isEqualTo(spot(6).name());
		assertThat(added.point()).isEqualTo(spot(6).point());
	}

	// ---- O5 ----

	@Test
	@DisplayName("AC-ED-O5 연산은 배열 순서대로 적용된다: [REMOVE 1번, ADD after=1] 과 [ADD after=1, REMOVE 1번] 의 결과가 다르다")
	void operationsApplyInArrayOrder() {
		List<WorkingItem> removeThenAdd = applyAll(fiveItems(), 0, remove(101L), add(spot(6), 1));
		List<WorkingItem> addThenRemove = applyAll(fiveItems(), 0, add(spot(6), 1), remove(101L));

		assertThat(keysOf(removeThenAdd)).as("ADD 위치는 REMOVE 적용 후 목록 기준(원래 2번 뒤)")
				.containsExactly(102L, null, 103L, 104L, 105L);
		assertThat(keysOf(addThenRemove)).containsExactly(null, 102L, 103L, 104L, 105L);
		assertThat(removeThenAdd).isNotEqualTo(addThenRemove);
	}

	@Test
	@DisplayName("AC-ED-O5 [REORDER, REMOVE] 는 재배열 뒤 제거하고, REMOVE 뒤의 REORDER 는 제거된 id 를 담을 수 없다")
	void reorderAndRemoveOrderMatters() {
		List<WorkingItem> reorderFirst = applyAll(fiveItems(), 0,
				reorder(105L, 104L, 103L, 102L, 101L), remove(103L));

		assertThat(keysOf(reorderFirst)).containsExactly(105L, 104L, 102L, 101L);
		// 제거된 103 을 포함한 5개 id 는 작업 목록의 키가 아니다(규칙 1: 404, 순열 불일치 400 으로 해석해도 거절이다).
		assertThatThrownBy(() -> applyAll(fiveItems(), 0, remove(103L), reorder(105L, 104L, 103L, 102L, 101L)))
				.isInstanceOfSatisfying(BusinessException.class, error -> assertThat(error.errorCode())
						.isIn(ErrorCode.JOURNEY_ITEM_NOT_FOUND, ErrorCode.INVALID_REQUEST));
		assertThat(keysOf(applyAll(fiveItems(), 0, remove(103L), reorder(105L, 104L, 102L, 101L))))
				.as("남은 4개 id 로 보내면 통과한다").containsExactly(105L, 104L, 102L, 101L);
	}

	// ---- O6 ----

	@Test
	@DisplayName("AC-ED-O6 REPLACE 한 자리는 키를 유지해 뒤 연산이 옛 itemId 로 가리킬 수 있다(REPLACE 후 REMOVE → 자리 제거, 새 행 없음)")
	void replacedSlotCanBeTargetedByOldKey() {
		List<WorkingItem> after = applyAll(fiveItems(), 0, replace(102L, spot(6)), remove(102L));

		assertThat(keysOf(after)).containsExactly(101L, 103L, 104L, 105L);
		assertThat(placeRefIdsOf(after)).doesNotContain(spot(6).placeRefId());
		assertThat(after).allMatch(item -> item.kind() == Kind.KEPT);
	}

	@Test
	@DisplayName("AC-ED-O6 REMOVE 한 itemId 로 뒤이어 REPLACE 하면 404 JOURNEY_ITEM_NOT_FOUND")
	void removedItemCannotBeReplaced() {
		assertRejected(() -> applyAll(fiveItems(), 0, remove(102L), replace(102L, spot(6))),
				ErrorCode.JOURNEY_ITEM_NOT_FOUND, null);
	}

	// ---- O7 ----

	@Test
	@DisplayName("AC-ED-O7 [ADD, REORDER] 는 400(새 항목은 키가 없다), [REORDER, ADD] 는 통과한다")
	void reorderAfterAddIsRejected() {
		assertRejected(() -> applyAll(fiveItems(), 0, add(spot(6), 1), reorder(105L, 104L, 103L, 102L, 101L)),
				ErrorCode.INVALID_REQUEST, REORDER_AFTER_ADD_MESSAGE);

		List<WorkingItem> reorderFirst = applyAll(fiveItems(), 0, reorder(105L, 104L, 103L, 102L, 101L),
				add(spot(6), 1));
		assertThat(keysOf(reorderFirst)).containsExactly(105L, null, 104L, 103L, 102L, 101L);
	}

	// ---- O8 ----

	@Test
	@DisplayName("AC-ED-O8 이미 일정에 있는 장소 ADD·다른 항목의 장소로 REPLACE·자기 자신으로 REPLACE 는 400 '이미 일정에 있는 장소입니다.'")
	void duplicatePlacesAreRejected() {
		assertRejected(() -> EditOperationApplier.apply(fiveItems(), 0, add(spot(3), 1), lookup),
				ErrorCode.INVALID_REQUEST, DUPLICATE_PLACE_MESSAGE);
		assertRejected(() -> EditOperationApplier.apply(fiveItems(), 0, replace(102L, spot(4)), lookup),
				ErrorCode.INVALID_REQUEST, DUPLICATE_PLACE_MESSAGE);
		assertRejected(() -> EditOperationApplier.apply(fiveItems(), 0, replace(102L, spot(2)), lookup),
				ErrorCode.INVALID_REQUEST, DUPLICATE_PLACE_MESSAGE);
	}

	@Test
	@DisplayName("AC-ED-O8 같은 요청에서 먼저 ADD 한 장소를 다시 ADD 해도 중복이다")
	void placeAddedEarlierInSameRequestIsDuplicate() {
		assertRejected(() -> applyAll(fiveItems(), 0, add(spot(6), 1), add(spot(6), 2)),
				ErrorCode.INVALID_REQUEST, DUPLICATE_PLACE_MESSAGE);
	}

	// ---- O9 ----

	@Test
	@DisplayName("AC-ED-O9 없는 itemId(다른 Journey 의 id 포함)는 REMOVE·REPLACE·REORDER 모두 404 JOURNEY_ITEM_NOT_FOUND")
	void unknownItemIdIsNotFound() {
		long foreignItemId = 999_001L;

		assertRejected(() -> EditOperationApplier.apply(fiveItems(), 0, remove(foreignItemId), lookup),
				ErrorCode.JOURNEY_ITEM_NOT_FOUND, null);
		assertRejected(() -> EditOperationApplier.apply(fiveItems(), 0, replace(foreignItemId, spot(6)), lookup),
				ErrorCode.JOURNEY_ITEM_NOT_FOUND, null);
		assertRejected(() -> EditOperationApplier.apply(fiveItems(), 0,
				reorder(101L, 102L, 103L, 104L, foreignItemId), lookup), ErrorCode.JOURNEY_ITEM_NOT_FOUND, null);
	}

	@Test
	@DisplayName("AC-ED-O9 존재하지 않는 장소는 404 PLACE_NOT_FOUND(ADD·REPLACE)")
	void unknownPlaceIsNotFound() {
		JourneyEditOperationDto addUnknown = new JourneyEditOperationDto(EditOperationType.ADD, null,
				new JourneyItemAddRequestDto(PlaceType.LOCAL_POI, 424_242L, 1), null, null);
		JourneyEditOperationDto replaceUnknown = new JourneyEditOperationDto(EditOperationType.REPLACE, 102L, null,
				new JourneyItemReplaceRequestDto(PlaceType.LOCAL_POI, 424_242L), null);

		assertRejected(() -> EditOperationApplier.apply(fiveItems(), 0, addUnknown, lookup),
				ErrorCode.PLACE_NOT_FOUND, null);
		assertRejected(() -> EditOperationApplier.apply(fiveItems(), 0, replaceUnknown, lookup),
				ErrorCode.PLACE_NOT_FOUND, null);
	}

	@Test
	@DisplayName("AC-ED-O9 afterSeqNo 가 현재 항목 수보다 크면 400(같으면 통과), 위치 범위 오류가 장소 조회보다 먼저다")
	void afterSeqNoAboveSizeIsRejected() {
		JourneyEditOperationDto outOfRangeUnknownPlace = new JourneyEditOperationDto(EditOperationType.ADD, null,
				new JourneyItemAddRequestDto(PlaceType.LOCAL_POI, 424_242L, 6), null, null);

		assertRejected(() -> EditOperationApplier.apply(fiveItems(), 0, add(spot(6), 6), lookup),
				ErrorCode.INVALID_REQUEST, RANGE_MESSAGE);
		assertRejected(() -> EditOperationApplier.apply(fiveItems(), 0, outOfRangeUnknownPlace, lookup),
				ErrorCode.INVALID_REQUEST, RANGE_MESSAGE);
		assertThat(EditOperationApplier.apply(fiveItems(), 0, add(spot(6), 5), lookup)).hasSize(6);
	}

	@Test
	@DisplayName("AC-ED-O9 REMOVE 로 줄어든 목록 크기를 기준으로 afterSeqNo 범위를 검사한다")
	void rangeUsesCurrentWorkingSize() {
		assertRejected(() -> applyAll(fiveItems(), 0, remove(101L), add(spot(6), 5)),
				ErrorCode.INVALID_REQUEST, RANGE_MESSAGE);
		assertThat(applyAll(fiveItems(), 0, remove(101L), add(spot(6), 4))).hasSize(5);
	}

	// ---- O10 ----

	@Test
	@DisplayName("AC-ED-O10 REORDER 는 모든 키를 정확히 한 번씩 담아야 한다(일부만 → 400, 모르는 id → 404)")
	void reorderRequiresFullPermutation() {
		assertRejected(() -> EditOperationApplier.apply(fiveItems(), 0, reorder(101L, 102L, 103L), lookup),
				ErrorCode.INVALID_REQUEST, PERMUTATION_MESSAGE);
		assertRejected(() -> EditOperationApplier.apply(fiveItems(), 0,
				reorder(101L, 102L, 103L, 104L, 888L), lookup), ErrorCode.JOURNEY_ITEM_NOT_FOUND, null);
	}

	// ---- C1 ----

	@Test
	@DisplayName("AC-ED-C1 완료 항목의 REMOVE·REPLACE·위치가 바뀌는 REORDER 는 400 '완료한 항목은 삭제·교체·순서 변경할 수 없습니다.'")
	void completedItemsCannotBeChanged() {
		EditScenario scenario = EditFixtures.scenario().completed(1, 2).build();
		List<WorkingItem> items = scenario.working();
		int frozen = scenario.frozenCount();

		assertThat(frozen).isEqualTo(2);
		assertRejected(() -> EditOperationApplier.apply(items, frozen, remove(101L), lookup),
				ErrorCode.INVALID_REQUEST, COMPLETED_MESSAGE);
		assertRejected(() -> EditOperationApplier.apply(items, frozen, replace(102L, spot(6)), lookup),
				ErrorCode.INVALID_REQUEST, COMPLETED_MESSAGE);
		assertRejected(() -> EditOperationApplier.apply(items, frozen, reorder(102L, 101L, 103L, 104L, 105L), lookup),
				ErrorCode.INVALID_REQUEST, COMPLETED_MESSAGE);
	}

	@Test
	@DisplayName("AC-ED-C1 완료 항목이라도 없는 itemId 의 404 가 완료 구간 400 보다 먼저다")
	void unknownIdIsReportedBeforeFrozenRules() {
		EditScenario scenario = EditFixtures.scenario().completed(1, 2).build();

		assertRejected(() -> EditOperationApplier.apply(scenario.working(), scenario.frozenCount(), remove(999L),
				lookup), ErrorCode.JOURNEY_ITEM_NOT_FOUND, null);
	}

	@Test
	@DisplayName("AC-ED-C2 완료 구간 뒤의 항목은 REMOVE·REPLACE·REORDER·ADD 가 허용되고 완료 항목은 그대로다")
	void itemsAfterFrozenPrefixAreEditable() {
		EditScenario scenario = EditFixtures.scenario().completed(1, 2).build();
		List<WorkingItem> items = scenario.working();
		int frozen = scenario.frozenCount();

		List<WorkingItem> removed = EditOperationApplier.apply(items, frozen, remove(104L), lookup);
		List<WorkingItem> reordered = EditOperationApplier.apply(items, frozen,
				reorder(101L, 102L, 105L, 104L, 103L), lookup);

		assertThat(keysOf(removed)).containsExactly(101L, 102L, 103L, 105L);
		assertThat(removed.subList(0, 2)).isEqualTo(items.subList(0, 2));
		assertThat(keysOf(reordered)).containsExactly(101L, 102L, 105L, 104L, 103L);
		assertThatCode(() -> EditOperationApplier.apply(items, frozen, replace(105L, spot(6)), lookup))
				.doesNotThrowAnyException();
	}

	// ---- C3 ----

	@Test
	@DisplayName("AC-ED-C3 1·3번 완료, 2번 미완료: 2번 REMOVE·REPLACE·이동은 400 '완료한 항목보다 앞선 구간은 변경할 수 없습니다.'")
	void uncompletedItemInsideFrozenPrefixIsLocked() {
		EditScenario scenario = EditFixtures.scenario().completed(1, 3).build();
		List<WorkingItem> items = scenario.working();
		int frozen = scenario.frozenCount();

		assertThat(frozen).isEqualTo(3);
		assertRejected(() -> EditOperationApplier.apply(items, frozen, remove(102L), lookup),
				ErrorCode.INVALID_REQUEST, BEFORE_COMPLETED_MESSAGE);
		assertRejected(() -> EditOperationApplier.apply(items, frozen, replace(102L, spot(6)), lookup),
				ErrorCode.INVALID_REQUEST, BEFORE_COMPLETED_MESSAGE);
		assertRejected(() -> EditOperationApplier.apply(items, frozen, reorder(101L, 104L, 103L, 102L, 105L), lookup),
				ErrorCode.INVALID_REQUEST, BEFORE_COMPLETED_MESSAGE);
	}

	@Test
	@DisplayName("AC-ED-C3 완료 접두 구간의 완료 항목이 움직이는 REORDER 는 완료 항목 규칙(규칙 2)이 우선한다")
	void movingCompletedItemUsesCompletedRule() {
		EditScenario scenario = EditFixtures.scenario().completed(1, 3).build();

		assertRejected(() -> EditOperationApplier.apply(scenario.working(), scenario.frozenCount(),
				reorder(102L, 101L, 103L, 104L, 105L), lookup), ErrorCode.INVALID_REQUEST, COMPLETED_MESSAGE);
	}

	// ---- C4 ----

	@Test
	@DisplayName("AC-ED-C4 afterSeqNo 가 마지막 완료 seqNo 보다 작으면 400, 같으면 허용(완료 항목 바로 뒤)")
	void addBeforeLastCompletedIsRejected() {
		EditScenario scenario = EditFixtures.scenario().completed(1, 3).build();
		List<WorkingItem> items = scenario.working();
		int frozen = scenario.frozenCount();

		assertRejected(() -> EditOperationApplier.apply(items, frozen, add(spot(6), 2), lookup),
				ErrorCode.INVALID_REQUEST, ADD_BEFORE_COMPLETED_MESSAGE);
		assertRejected(() -> EditOperationApplier.apply(items, frozen, add(spot(6), 0), lookup),
				ErrorCode.INVALID_REQUEST, ADD_BEFORE_COMPLETED_MESSAGE);
		List<WorkingItem> atBoundary = EditOperationApplier.apply(items, frozen, add(spot(6), 3), lookup);
		assertThat(keysOf(atBoundary)).containsExactly(101L, 102L, 103L, null, 104L, 105L);
	}

	// ---- C6 ----

	@Test
	@DisplayName("AC-ED-C6 모든 항목이 완료면 REMOVE 는 400, 맨 뒤 ADD 는 허용된다(그 앞은 400)")
	void everythingCompletedAllowsOnlyAppend() {
		EditScenario scenario = EditFixtures.scenario().completed(1, 2, 3, 4, 5).build();
		List<WorkingItem> items = scenario.working();
		int frozen = scenario.frozenCount();

		assertThat(frozen).isEqualTo(5);
		assertRejected(() -> EditOperationApplier.apply(items, frozen, remove(105L), lookup),
				ErrorCode.INVALID_REQUEST, COMPLETED_MESSAGE);
		assertRejected(() -> EditOperationApplier.apply(items, frozen, add(spot(6), 4), lookup),
				ErrorCode.INVALID_REQUEST, ADD_BEFORE_COMPLETED_MESSAGE);
		assertThat(keysOf(EditOperationApplier.apply(items, frozen, add(spot(6), 5), lookup)))
				.containsExactly(101L, 102L, 103L, 104L, 105L, null);
	}
}
