package com.npjourney.journey.entity;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.BusinessAssertions;
import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.embeddable.PlaceRef;
import com.npjourney.common.embeddable.SourceInfo;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.exception.ErrorCode;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Arrays;
import java.util.List;
import org.hibernate.annotations.DynamicUpdate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.test.util.ReflectionTestUtils;

/**
 * edit 슬라이스가 추가한 엔티티 메서드(AC-ED-Y1~Y4). 기존 JourneyMutationMethodsTest 는 수정하지 않고(기존 2399건 불변)
 * 이 새 클래스가 Handoff 6.14 의 "JourneyMutationMethodsTest 확장"을 대신한다.
 */
@DisplayName("edit 엔티티 메서드: Journey.findItem·removeItem·restartReasonGeneration, JourneyItem.moveTo (Spring 없음)")
class JourneyEditEntityMethodsTest {

	private static final OffsetDateTime ARRIVAL = OffsetDateTime.parse("2026-10-17T09:10:00+09:00");
	private static final OffsetDateTime LEAVE = OffsetDateTime.parse("2026-10-17T10:40:00+09:00");

	private static JourneyItem newItem(int seqNo, long itemId) {
		JourneyItem item = JourneyItem.create(seqNo, new PlaceRef(PlaceType.LOCAL_POI, 900_000L + seqNo),
				"장소-" + seqNo, new GeoPoint(35.5, 126.88), PlaceCategory.FOOD,
				new SourceInfo(DataSource.PLAN_B_TEAM, null), AddedVia.INITIAL);
		item.schedule(ARRIVAL, LEAVE, 60, 5, true);
		ReflectionTestUtils.setField(item, "itemId", itemId);
		return item;
	}

	/** 항목 3개(itemId 101~103, seqNo 1~3)를 가진 Journey. */
	private static Journey journeyWithThreeItems() {
		Journey journey = Journey.create(null, null, ParkName.NAEJANGSAN, "내장산 국립공원 당일여행",
				DurationType.DAY_TRIP, TransportType.PRIVATE_CAR, LocalDate.of(2026, 10, 17));
		for (int seqNo = 1; seqNo <= 3; seqNo++) {
			journey.addItem(newItem(seqNo, 100L + seqNo));
		}
		return journey;
	}

	// ---- Y1 ----

	@Test
	@DisplayName("AC-ED-Y1 findItem: 이 Journey 의 itemId 면 그 항목(같은 인스턴스)을, 없는 itemId·null 이면 empty 를 돌려준다")
	void findItemReturnsOptional() {
		Journey journey = journeyWithThreeItems();
		JourneyItem second = journey.getItems().get(1);

		assertThat(journey.findItem(102L)).containsSame(second);
		assertThat(journey.findItem(999L)).isEmpty();
		assertThat(journey.findItem(null)).isEmpty();
		assertThat(journey.getItems()).hasSize(3);
	}

	@Test
	@DisplayName("AC-ED-Y1 removeItem: 항목이 목록에서 사라지고 다른 항목은 순서·값이 그대로다")
	void removeItemDropsOnlyThatItem() {
		Journey journey = journeyWithThreeItems();
		JourneyItem first = journey.getItems().get(0);
		JourneyItem third = journey.getItems().get(2);

		journey.removeItem(102L);

		assertThat(journey.getItems()).containsExactly(first, third);
		assertThat(journey.findItem(102L)).isEmpty();
		assertThat(first.getSeqNo()).isEqualTo(1);
		assertThat(third.getSeqNo()).isEqualTo(3);
		assertThat(third.getPlaceName()).isEqualTo("장소-3");
	}

	@Test
	@DisplayName("AC-ED-Y1 removeItem: 없는 itemId 는 BusinessException(JOURNEY_ITEM_NOT_FOUND) 이고 목록은 그대로다")
	void removeUnknownItemThrows() {
		Journey journey = journeyWithThreeItems();
		List<JourneyItem> before = List.copyOf(journey.getItems());

		BusinessAssertions.assertBusiness(() -> journey.removeItem(999L), ErrorCode.JOURNEY_ITEM_NOT_FOUND);

		assertThat(journey.getItems()).containsExactlyElementsOf(before);
	}

	// ---- Y2 ----

	@ParameterizedTest(name = "[{index}] {0} → PENDING")
	@EnumSource(ReasonStatus.class)
	@DisplayName("AC-ED-Y2 restartReasonGeneration: DONE·FAILED·PENDING 모두 PENDING 이 되고 다른 필드는 불변이다")
	void restartReasonGenerationSetsPending(ReasonStatus from) {
		Journey journey = journeyWithThreeItems();
		journey.updateMemo("메모");
		journey.changeStatus(JourneyStatus.IN_PROGRESS);
		journey.markReasonStatus(from);
		journey.getItems().get(0).updateReason("이유-1");

		journey.restartReasonGeneration();

		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.PENDING);
		assertThat(journey.getStatus()).isEqualTo(JourneyStatus.IN_PROGRESS);
		assertThat(journey.getTitle()).isEqualTo("내장산 국립공원 당일여행");
		assertThat(journey.getMemo()).isEqualTo("메모");
		assertThat(journey.getItems()).hasSize(3);
		assertThat(journey.getItems().get(0).getRecommendReason()).as("유지 항목의 이유는 건드리지 않는다")
				.isEqualTo("이유-1");
	}

	// ---- Y3 ----

	@Test
	@DisplayName("AC-ED-Y3 moveTo: seqNo 만 바뀌고 장소·시각·이동·완료·이유는 그대로다")
	void moveToChangesOnlySeqNo() {
		JourneyItem item = newItem(2, 102L);
		item.markCompleted();
		item.updateReason("이유");

		item.moveTo(7);

		assertThat(item.getSeqNo()).isEqualTo(7);
		assertThat(item.getItemId()).isEqualTo(102L);
		assertThat(item.getPlaceName()).isEqualTo("장소-2");
		assertThat(item.getPlaceRef().getPlaceRefId()).isEqualTo(900_002L);
		assertThat(item.getArrivalTime()).isEqualTo(ARRIVAL);
		assertThat(item.getDepartureTime()).isEqualTo(LEAVE);
		assertThat(item.getDurationMin()).isEqualTo(60);
		assertThat(item.getTravelTimeToNextMin()).isEqualTo(5);
		assertThat(item.isTravelEstimated()).isTrue();
		assertThat(item.isCompleted()).isTrue();
		assertThat(item.getRecommendReason()).isEqualTo("이유");
		assertThat(item.getAddedVia()).isEqualTo(AddedVia.INITIAL);
	}

	@Test
	@DisplayName("AC-ED-Y3 moveTo 로 두 항목의 seqNo 를 맞바꿀 수 있다(교환)")
	void moveToSwapsSeqNos() {
		Journey journey = journeyWithThreeItems();
		JourneyItem first = journey.getItems().get(0);
		JourneyItem second = journey.getItems().get(1);

		first.moveTo(2);
		second.moveTo(1);

		assertThat(first.getSeqNo()).isEqualTo(2);
		assertThat(second.getSeqNo()).isEqualTo(1);
	}

	// ---- Y4 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(classes = {Journey.class, JourneyItem.class})
	@DisplayName("AC-ED-Y4 public set* 메서드와 public 필드가 없다(기존 AC-JR-E7 유지)")
	void hasNoPublicSettersOrFields(Class<?> type) {
		assertThat(Arrays.stream(type.getMethods()).map(Method::getName).filter(name -> name.startsWith("set")))
				.isEmpty();
		assertThat(type.getFields()).isEmpty();
		assertThat(Arrays.stream(type.getDeclaredFields()).filter(field -> Modifier.isPublic(field.getModifiers()))
				.map(Field::getName)).isEmpty();
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(classes = {Journey.class, JourneyItem.class})
	@DisplayName("AC-ED-Y4 @DynamicUpdate 가 유지된다")
	void keepsDynamicUpdate(Class<?> type) {
		assertThat(type.getAnnotation(DynamicUpdate.class)).isNotNull();
	}
}
