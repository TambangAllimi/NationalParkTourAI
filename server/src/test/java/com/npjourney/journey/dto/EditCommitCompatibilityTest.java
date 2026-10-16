package com.npjourney.journey.dto;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.EditType;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.ReplanReason;
import java.lang.reflect.RecordComponent;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * AC-RP-Y1: EditCommit 이 reasonCodes·reasonText·departureTime 을 더해도 기존 9인자 호출부(편집)와 equals 비교가 그대로다.
 * 기존 JourneyEditServiceTest·JourneyEditApplyIntegrationTest 가 이 보조 생성자에 기댄다.
 */
@DisplayName("EditCommit 호환 (AC-RP-Y1, Spring 없음)")
class EditCommitCompatibilityTest {

	private static final OffsetDateTime DEPARTURE = OffsetDateTime.parse("2026-10-17T09:30:00+09:00");

	private static EditCommitItem item(Long keptItemId) {
		return new EditCommitItem(keptItemId, PlaceType.LOCAL_POI, 900_001L, "장소", PlaceCategory.FOOD, 35.1, 127.1,
				DataSource.PLAN_B_TEAM, null, AddedVia.INITIAL, OffsetDateTime.parse("2026-10-17T10:00:00+09:00"),
				OffsetDateTime.parse("2026-10-17T11:00:00+09:00"), 60, null, false);
	}

	private static EditCommit nineArg() {
		return new EditCommit("fp", EditType.MANUAL_EDIT, List.of(item(101L)), 12, true, 34, false, 1, List.of(103L));
	}

	@Test
	@DisplayName("AC-RP-Y1 9인자 생성자는 reasonCodes=[], reasonText=null, departureTime=null 인 12인자 값과 equals·hashCode 가 같다")
	void nineArgEqualsTwelveArgWithDefaults() {
		EditCommit legacy = nineArg();
		EditCommit explicit = new EditCommit("fp", EditType.MANUAL_EDIT, List.of(item(101L)), 12, true, 34, false, 1,
				List.of(103L), List.of(), null, null);

		assertThat(legacy).isEqualTo(explicit);
		assertThat(legacy.hashCode()).isEqualTo(explicit.hashCode());
		assertThat(legacy.reasonCodes()).isEmpty();
		assertThat(legacy.reasonText()).isNull();
		assertThat(legacy.departureTime()).isNull();
	}

	@Test
	@DisplayName("AC-RP-Y1 기존 구성요소 9개의 순서·이름은 그대로이고 뒤에 reasonCodes·reasonText·departureTime 이 붙는다")
	void componentOrderIsPreserved() {
		List<String> names = Arrays.stream(EditCommit.class.getRecordComponents()).map(RecordComponent::getName)
				.toList();

		assertThat(names).containsExactly("baseFingerprint", "editType", "items", "originTravelMin",
				"originTravelEstimated", "returnTravelMin", "returnTravelEstimated", "firstChangedIndex",
				"removedByRemoveOp", "reasonCodes", "reasonText", "departureTime");
	}

	@Test
	@DisplayName("AC-RP-Y1 reasonCodes 에 null 을 주면 빈 목록이고, 값은 방어적 복사되어 원본을 바꿔도 영향이 없다")
	void reasonCodesAreNullSafeAndDefensivelyCopied() {
		EditCommit withNull = new EditCommit("fp", EditType.REPLAN, List.of(item(null)), 1, false, 1, false, 0,
				List.of(), null, "텍스트", DEPARTURE);
		List<ReplanReason> source = new ArrayList<>(List.of(ReplanReason.REDUCE_WALK));
		EditCommit copied = new EditCommit("fp", EditType.REPLAN, List.of(item(null)), 1, false, 1, false, 0,
				List.of(), source, null, null);
		source.add(ReplanReason.ADD_REST);

		assertThat(withNull.reasonCodes()).isEmpty();
		assertThat(copied.reasonCodes()).containsExactly(ReplanReason.REDUCE_WALK);
		assertThatThrownBy(() -> copied.reasonCodes().add(ReplanReason.DELAY))
				.isInstanceOf(UnsupportedOperationException.class);
	}

	@Test
	@DisplayName("AC-RP-Y1 재계획 값(사유 코드·텍스트·출발 시각)은 그대로 담기고 equals 에 반영된다")
	void replanValuesAreKeptAndAffectEquality() {
		EditCommit replan = new EditCommit("fp", EditType.REPLAN, List.of(item(null)), 1, false, 1, false, 0,
				List.of(), List.of(ReplanReason.ADD_REST), "쉬고 싶어요", DEPARTURE);
		EditCommit other = new EditCommit("fp", EditType.REPLAN, List.of(item(null)), 1, false, 1, false, 0,
				List.of(), List.of(ReplanReason.ADD_REST), "쉬고 싶어요", null);

		assertThat(replan.reasonCodes()).containsExactly(ReplanReason.ADD_REST);
		assertThat(replan.reasonText()).isEqualTo("쉬고 싶어요");
		assertThat(replan.departureTime()).isEqualTo(DEPARTURE);
		assertThat(replan).isNotEqualTo(other);
	}

	@Test
	@DisplayName("EditCommit 은 보조 생성자를 포함해 public 생성자가 정확히 2개(9인자·12인자)다")
	void twoPublicConstructors() {
		List<Integer> parameterCounts = Arrays.stream(EditCommit.class.getConstructors())
				.map(constructor -> constructor.getParameterCount()).sorted().toList();

		assertThat(parameterCounts).containsExactly(9, 12);
	}
}
