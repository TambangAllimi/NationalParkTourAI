package com.npjourney.journey.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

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
import java.util.stream.Stream;
import org.hibernate.annotations.DynamicUpdate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;

/**
 * journey-read 슬라이스가 쓰는 도메인 메서드를 Spring 없이 직접 고정한다(AC-JR-E1~E8).
 * 기존 메서드라 RED 가 아니라 즉시 GREEN 이어도 된다(커버리지 보호가 목적).
 */
@DisplayName("Journey·JourneyItem·JourneyStatus 변경 메서드 (Spring 없음)")
class JourneyMutationMethodsTest {

	private static final LocalDate DATE = LocalDate.of(2026, 10, 17);
	private static final OffsetDateTime ARRIVAL = OffsetDateTime.parse("2026-10-17T09:10:00+09:00");
	private static final OffsetDateTime LEAVE = OffsetDateTime.parse("2026-10-17T10:40:00+09:00");

	private static Journey newJourney() {
		return Journey.create(null, null, ParkName.NAEJANGSAN, "내장산 국립공원 당일여행", DurationType.DAY_TRIP,
				TransportType.PRIVATE_CAR, DATE);
	}

	private static Journey journeyAt(JourneyStatus status) {
		Journey journey = newJourney();
		if (status.ordinal() >= JourneyStatus.IN_PROGRESS.ordinal()) {
			journey.changeStatus(JourneyStatus.IN_PROGRESS);
		}
		if (status.ordinal() >= JourneyStatus.COMPLETED.ordinal()) {
			journey.changeStatus(JourneyStatus.COMPLETED);
		}
		return journey;
	}

	private static JourneyItem newItem(int seqNo) {
		JourneyItem item = JourneyItem.create(seqNo, new PlaceRef(PlaceType.LOCAL_POI, 900000L + seqNo), "장소-" + seqNo,
				new GeoPoint(35.5, 126.88), PlaceCategory.FOOD, new SourceInfo(DataSource.PLAN_B_TEAM, null),
				AddedVia.INITIAL);
		item.schedule(ARRIVAL, LEAVE, 60, 5, true);
		return item;
	}

	// ---- E1 rename ----

	@Test
	@DisplayName("AC-JR-E1 rename: 제목만 바뀌고 다른 필드는 불변이다")
	void renameChangesOnlyTitle() {
		Journey journey = newJourney();
		journey.updateMemo("메모");

		journey.rename("새 제목");

		assertThat(journey.getTitle()).isEqualTo("새 제목");
		assertThat(journey.getRegion()).isEqualTo(ParkName.NAEJANGSAN);
		assertThat(journey.getStatus()).isEqualTo(JourneyStatus.PLANNING);
		assertThat(journey.getDurationType()).isEqualTo(DurationType.DAY_TRIP);
		assertThat(journey.getTransport()).isEqualTo(TransportType.PRIVATE_CAR);
		assertThat(journey.getStartDate()).isEqualTo(DATE);
		assertThat(journey.getMemo()).isEqualTo("메모");
		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.DONE);
		assertThat(journey.getItems()).isEmpty();
	}

	@Test
	@DisplayName("AC-JR-E1 rename(null) 은 title 을 null 로 반영한다(nullable 컬럼)")
	void renameAcceptsNull() {
		Journey journey = newJourney();

		journey.rename(null);

		assertThat(journey.getTitle()).isNull();
	}

	// ---- E2 updateMemo ----

	@ParameterizedTest(name = "[{index}] 메모 값 그대로 저장")
	@ValueSource(strings = {"오늘 단풍이 좋았다", "", "   ", "줄\n바꿈 <script>alert(1)</script> 😀"})
	@DisplayName("AC-JR-E2 updateMemo: 값·빈 문자열·공백·특수 문자를 변형 없이 저장한다")
	void updateMemoKeepsValue(String memo) {
		Journey journey = newJourney();

		journey.updateMemo(memo);

		assertThat(journey.getMemo()).isEqualTo(memo);
	}

	@Test
	@DisplayName("AC-JR-E2 updateMemo: null 은 메모를 지우고 500자 문자열도 그대로 저장한다(길이 검증은 DTO 몫)")
	void updateMemoClearsAndAcceptsLongValue() {
		Journey journey = newJourney();
		journey.updateMemo("기존 메모");

		journey.updateMemo(null);
		assertThat(journey.getMemo()).isNull();

		String fiveHundred = "가".repeat(500);
		journey.updateMemo(fiveHundred);
		assertThat(journey.getMemo()).hasSize(500).isEqualTo(fiveHundred);
		assertThat(journey.getTitle()).isEqualTo("내장산 국립공원 당일여행");
		assertThat(journey.getStatus()).isEqualTo(JourneyStatus.PLANNING);
	}

	// ---- E3 changeStatus ----

	static Stream<Arguments> statusMatrix() {
		List<List<JourneyStatus>> allowed = List.of(
				List.of(JourneyStatus.PLANNING, JourneyStatus.IN_PROGRESS),
				List.of(JourneyStatus.IN_PROGRESS, JourneyStatus.COMPLETED));
		Stream.Builder<Arguments> builder = Stream.builder();
		for (JourneyStatus current : JourneyStatus.values()) {
			for (JourneyStatus next : JourneyStatus.values()) {
				builder.add(Arguments.of(current, next, allowed.contains(List.of(current, next))));
			}
		}
		return builder.build();
	}

	@ParameterizedTest(name = "[{index}] {0} → {1} 허용={2}")
	@MethodSource("statusMatrix")
	@DisplayName("AC-JR-E3 changeStatus 9조합: 허용 2개는 상태가 바뀌고 나머지 7개는 INVALID_STATUS_TRANSITION 이며 상태 불변")
	void changeStatusMatrix(JourneyStatus current, JourneyStatus next, boolean allowed) {
		Journey journey = journeyAt(current);

		if (allowed) {
			assertThatCode(() -> journey.changeStatus(next)).doesNotThrowAnyException();
			assertThat(journey.getStatus()).isEqualTo(next);
			return;
		}
		BusinessAssertions.assertBusiness(() -> journey.changeStatus(next), ErrorCode.INVALID_STATUS_TRANSITION);
		assertThat(journey.getStatus()).isEqualTo(current);
	}

	@ParameterizedTest(name = "[{index}] {0} 에서 null")
	@EnumSource(JourneyStatus.class)
	@DisplayName("AC-JR-E3 changeStatus(null) 은 NPE 가 아니라 INVALID_STATUS_TRANSITION 이며 상태 불변")
	void changeStatusNullIsInvalidTransition(JourneyStatus current) {
		Journey journey = journeyAt(current);

		BusinessAssertions.assertBusiness(() -> journey.changeStatus(null), ErrorCode.INVALID_STATUS_TRANSITION);

		assertThat(journey.getStatus()).isEqualTo(current);
	}

	@Test
	@DisplayName("AC-JR-E3 changeStatus 는 상태 외 필드(제목·메모·이유 상태)를 건드리지 않는다")
	void changeStatusKeepsOtherFields() {
		Journey journey = newJourney();
		journey.updateMemo("메모");
		journey.markReasonStatus(ReasonStatus.PENDING);

		journey.changeStatus(JourneyStatus.IN_PROGRESS);

		assertThat(journey.getTitle()).isEqualTo("내장산 국립공원 당일여행");
		assertThat(journey.getMemo()).isEqualTo("메모");
		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.PENDING);
	}

	// ---- E4 markCompleted / unmarkCompleted ----

	@Test
	@DisplayName("AC-JR-E4 markCompleted: false → true, 반복 호출해도 true(멱등)")
	void markCompletedIsIdempotent() {
		JourneyItem item = newItem(1);
		assertThat(item.isCompleted()).isFalse();

		item.markCompleted();
		item.markCompleted();

		assertThat(item.isCompleted()).isTrue();
	}

	@Test
	@DisplayName("AC-JR-E4 unmarkCompleted: true → false, 반복 호출해도 false, 이미 false 여도 예외 없음")
	void unmarkCompletedIsIdempotent() {
		JourneyItem item = newItem(1);
		item.markCompleted();

		item.unmarkCompleted();
		item.unmarkCompleted();

		assertThat(item.isCompleted()).isFalse();
	}

	@Test
	@DisplayName("AC-JR-E4 완료 표시는 같은 Journey 의 다른 항목과 다른 필드를 바꾸지 않는다")
	void markCompletedDoesNotTouchOthers() {
		Journey journey = newJourney();
		JourneyItem first = newItem(1);
		JourneyItem second = newItem(2);
		journey.addItem(first);
		journey.addItem(second);

		first.markCompleted();

		assertThat(second.isCompleted()).isFalse();
		assertThat(first.getSeqNo()).isEqualTo(1);
		assertThat(first.getPlaceName()).isEqualTo("장소-1");
		assertThat(first.getArrivalTime()).isEqualTo(ARRIVAL);
		assertThat(first.getRecommendReason()).isNull();
		assertThat(journey.getStatus()).isEqualTo(JourneyStatus.PLANNING);
	}

	// ---- E5 updateReason ----

	@Test
	@DisplayName("AC-JR-E5 updateReason: 값 저장 → 덮어쓰기 → null, 다른 필드는 불변")
	void updateReasonSetsOverwritesAndClears() {
		JourneyItem item = newItem(1);
		assertThat(item.getRecommendReason()).isNull();

		item.updateReason("첫 이유");
		assertThat(item.getRecommendReason()).isEqualTo("첫 이유");
		item.updateReason("두번째 이유");
		assertThat(item.getRecommendReason()).isEqualTo("두번째 이유");
		item.updateReason(null);
		assertThat(item.getRecommendReason()).isNull();

		assertThat(item.getPlaceName()).isEqualTo("장소-1");
		assertThat(item.getDurationMin()).isEqualTo(60);
		assertThat(item.isCompleted()).isFalse();
	}

	// ---- E6 markReasonStatus ----

	@Test
	@DisplayName("AC-JR-E6 markReasonStatus: PENDING → DONE → FAILED 값이 그대로 저장된다")
	void markReasonStatusKeepsGivenValue() {
		Journey journey = newJourney();

		journey.markReasonStatus(ReasonStatus.PENDING);
		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.PENDING);
		journey.markReasonStatus(ReasonStatus.DONE);
		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.DONE);
		journey.markReasonStatus(ReasonStatus.FAILED);
		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.FAILED);
		assertThat(journey.getStatus()).isEqualTo(JourneyStatus.PLANNING);
	}

	// ---- E7 구조 ----

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(classes = {Journey.class, JourneyItem.class})
	@DisplayName("AC-JR-E7 public set* 메서드와 public 필드가 없다")
	void hasNoPublicSettersOrFields(Class<?> type) {
		assertThat(Arrays.stream(type.getMethods()).map(Method::getName).filter(name -> name.startsWith("set")))
				.isEmpty();
		assertThat(type.getFields()).isEmpty();
		assertThat(Arrays.stream(type.getDeclaredFields()).filter(field -> Modifier.isPublic(field.getModifiers()))
				.map(Field::getName)).isEmpty();
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@ValueSource(classes = {Journey.class, JourneyItem.class})
	@DisplayName("AC-JR-E7 @DynamicUpdate 가 붙어 있다(Step E 갱신이 사용자 변경을 덮어쓰지 않도록)")
	void hasDynamicUpdate(Class<?> type) {
		assertThat(type.getAnnotation(DynamicUpdate.class)).isNotNull();
	}

	// ---- E8 JourneyStatus.canChangeTo ----

	@Test
	@DisplayName("AC-JR-E8 canChangeTo(null) 은 모든 상태에서 false 다")
	void canChangeToNullIsFalse() {
		for (JourneyStatus status : JourneyStatus.values()) {
			assertThat(status.canChangeTo(null)).as("%s → null", status).isFalse();
		}
	}

	@ParameterizedTest(name = "[{index}] {0} → {1} = {2}")
	@MethodSource("statusMatrix")
	@DisplayName("AC-JR-E8 canChangeTo 3×3 매트릭스: 허용은 PLANNING→IN_PROGRESS, IN_PROGRESS→COMPLETED 둘뿐")
	void canChangeToMatrix(JourneyStatus current, JourneyStatus next, boolean allowed) {
		assertThat(current.canChangeTo(next)).isEqualTo(allowed);
	}
}
