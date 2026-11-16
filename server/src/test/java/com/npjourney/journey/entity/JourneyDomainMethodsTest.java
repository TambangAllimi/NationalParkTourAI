package com.npjourney.journey.entity;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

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
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.user.entity.AppUser;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("Journey·JourneyItem 도메인 메서드 (Spring 없음)")
class JourneyDomainMethodsTest {

	private static final OffsetDateTime DEPARTURE = OffsetDateTime.parse("2026-10-17T08:00:00+09:00");
	private static final OffsetDateTime ARRIVAL = OffsetDateTime.parse("2026-10-17T09:10:00+09:00");
	private static final OffsetDateTime LEAVE = OffsetDateTime.parse("2026-10-17T10:40:00+09:00");

	private static Journey newJourney() {
		return Journey.create(null, null, ParkName.NAEJANGSAN, "내장산 국립공원 당일여행", DurationType.DAY_TRIP,
				TransportType.PRIVATE_CAR, LocalDate.of(2026, 10, 17));
	}

	private static JourneyItem newItem(int seqNo) {
		return JourneyItem.create(seqNo, new PlaceRef(PlaceType.LOCAL_POI, 900002L), "정읍 한식당(샘플)",
				new GeoPoint(35.5, 126.88), PlaceCategory.FOOD, new SourceInfo(DataSource.PLAN_B_TEAM, null),
				AddedVia.INITIAL);
	}

	// ---- AC-N1 recordDeparture ----

	@Test
	@DisplayName("AC-N1 recordDeparture 전에는 originTravelEstimated=false, 출발 관련 값은 모두 null")
	void departureStartsEmpty() {
		Journey journey = newJourney();

		assertThat(journey.isOriginTravelEstimated()).isFalse();
		assertThat(journey.isReturnTravelEstimated()).isFalse();
		assertThat(journey.getOriginName()).isNull();
		assertThat(journey.getOrigin()).isNull();
		assertThat(journey.getDepartureTime()).isNull();
		assertThat(journey.getOriginTravelMin()).isNull();
		assertThat(journey.getReturnTravelMin()).isNull();
	}

	@Test
	@DisplayName("AC-N1 recordDeparture 7개 값이 getter 로 그대로 나온다")
	void recordsDeparture() {
		Journey journey = newJourney();
		GeoPoint origin = new GeoPoint(35.847, 127.13);

		journey.recordDeparture("전주시 덕진구", origin, DEPARTURE, 70, true, 60, true);

		assertThat(journey.getOriginName()).isEqualTo("전주시 덕진구");
		assertThat(journey.getOrigin()).isEqualTo(origin);
		assertThat(journey.getDepartureTime()).isEqualTo(DEPARTURE);
		assertThat(journey.getOriginTravelMin()).isEqualTo(70);
		assertThat(journey.isOriginTravelEstimated()).isTrue();
		assertThat(journey.getReturnTravelMin()).isEqualTo(60);
		assertThat(journey.isReturnTravelEstimated()).isTrue();
	}

	@Test
	@DisplayName("AC-N1 originTravelMin·returnTravelMin 이 null 이어도 허용하고 추정 플래그는 별개로 기록된다")
	void recordsDepartureWithNullMinutes() {
		Journey journey = newJourney();

		journey.recordDeparture("출발지", new GeoPoint(35.0, 127.0), DEPARTURE, null, false, null, true);

		assertThat(journey.getOriginTravelMin()).isNull();
		assertThat(journey.getReturnTravelMin()).isNull();
		assertThat(journey.isOriginTravelEstimated()).isFalse();
		assertThat(journey.isReturnTravelEstimated()).isTrue();
	}

	// ---- AC-N2 schedule ----

	@Test
	@DisplayName("AC-N2 schedule 5개 값이 getter 로 그대로 나온다")
	void schedulesItem() {
		JourneyItem item = newItem(1);

		item.schedule(ARRIVAL, LEAVE, 90, 5, true);

		assertThat(item.getArrivalTime()).isEqualTo(ARRIVAL);
		assertThat(item.getDepartureTime()).isEqualTo(LEAVE);
		assertThat(item.getDurationMin()).isEqualTo(90);
		assertThat(item.getTravelTimeToNextMin()).isEqualTo(5);
		assertThat(item.isTravelEstimated()).isTrue();
	}

	@Test
	@DisplayName("AC-N2 travelTimeToNextMin=null(마지막 항목)을 허용한다")
	void schedulesLastItemWithoutNextTravel() {
		JourneyItem item = newItem(3);

		item.schedule(ARRIVAL, LEAVE, 40, null, false);

		assertThat(item.getTravelTimeToNextMin()).isNull();
		assertThat(item.isTravelEstimated()).isFalse();
		assertThat(item.getDurationMin()).isEqualTo(40);
	}

	// ---- AC-N3 assignOwner ----

	@Test
	@DisplayName("AC-N3 assignOwner(user, session) 후 getUser·getSession 이 인자 그대로다")
	void assignsOwner() {
		Journey journey = newJourney();
		AppUser user = AppUser.createGuest("user-a");
		SessionCondition session = SessionCondition.create("session-1", user);

		journey.assignOwner(user, session);

		assertThat(journey.getUser()).isSameAs(user);
		assertThat(journey.getSession()).isSameAs(session);
	}

	@Test
	@DisplayName("AC-N3 user 가 null 이면 NullPointerException, 세션도 연결되지 않는다")
	void rejectsNullUser() {
		Journey journey = newJourney();
		SessionCondition session = SessionCondition.create("session-1", null);

		assertThatThrownBy(() -> journey.assignOwner(null, session)).isInstanceOf(NullPointerException.class);
		assertThat(journey.getSession()).isNull();
	}

	@Test
	@DisplayName("AC-N3 session 이 null 이면 NullPointerException, 사용자도 연결되지 않는다")
	void rejectsNullSession() {
		Journey journey = newJourney();
		AppUser user = AppUser.createGuest("user-a");

		assertThatThrownBy(() -> journey.assignOwner(user, null)).isInstanceOf(NullPointerException.class);
		assertThat(journey.getUser()).isNull();
	}

	@Test
	@DisplayName("AC-N3 이미 연결된 뒤 다시 호출하면 IllegalStateException, 기존 연결은 유지된다")
	void rejectsReassignment() {
		Journey journey = newJourney();
		AppUser user = AppUser.createGuest("user-a");
		SessionCondition session = SessionCondition.create("session-1", user);
		journey.assignOwner(user, session);
		AppUser other = AppUser.createGuest("user-b");
		SessionCondition otherSession = SessionCondition.create("session-2", other);

		assertThatThrownBy(() -> journey.assignOwner(other, otherSession)).isInstanceOf(IllegalStateException.class);
		assertThat(journey.getUser()).isSameAs(user);
		assertThat(journey.getSession()).isSameAs(session);
	}

	@Test
	@DisplayName("AC-N3 create(user, session, ...) 로 이미 연결된 Journey 에도 assignOwner 는 IllegalStateException")
	void rejectsAssignOnAlreadyOwnedJourney() {
		AppUser user = AppUser.createGuest("user-a");
		SessionCondition session = SessionCondition.create("session-1", user);
		Journey owned = Journey.create(user, session, ParkName.NAEJANGSAN, "t", DurationType.DAY_TRIP,
				TransportType.PRIVATE_CAR, LocalDate.of(2026, 10, 17));

		assertThatThrownBy(() -> owned.assignOwner(user, session)).isInstanceOf(IllegalStateException.class);
	}

	// ---- AC-N4 구조 ----

	@ParameterizedTest(name = "AC-N4: {0} 에 public set* 메서드가 없다")
	@ValueSource(classes = {Journey.class, JourneyItem.class})
	void hasNoPublicSetters(Class<?> type) {
		assertThat(Arrays.stream(type.getMethods())
				.filter(method -> method.getName().startsWith("set"))
				.map(Method::getName)
				.toList()).isEmpty();
	}

	@ParameterizedTest(name = "AC-N4: {0} 에 public 필드가 없다")
	@ValueSource(classes = {Journey.class, JourneyItem.class})
	void hasNoPublicFields(Class<?> type) {
		assertThat(type.getFields()).isEmpty();
		assertThat(Arrays.stream(type.getDeclaredFields()).filter(field -> Modifier.isPublic(field.getModifiers()))
				.map(Field::getName).toList()).isEmpty();
	}

	// ---- AC-N5 회귀 ----

	@Test
	@DisplayName("AC-N5 기존 create: 헤더 값과 기본값(status=PLANNING, reasonStatus=DONE, 항목 없음)")
	void createKeepsDefaults() {
		Journey journey = newJourney();

		assertThat(journey.getRegion()).isEqualTo(ParkName.NAEJANGSAN);
		assertThat(journey.getTitle()).isEqualTo("내장산 국립공원 당일여행");
		assertThat(journey.getDurationType()).isEqualTo(DurationType.DAY_TRIP);
		assertThat(journey.getTransport()).isEqualTo(TransportType.PRIVATE_CAR);
		assertThat(journey.getStartDate()).isEqualTo(LocalDate.of(2026, 10, 17));
		assertThat(journey.getStatus()).isEqualTo(JourneyStatus.PLANNING);
		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.DONE);
		assertThat(journey.getItems()).isEmpty();
	}

	@Test
	@DisplayName("AC-N5 addItem 은 항목을 붙이고 item.getJourney() 가 헤더가 된다")
	void addItemAttachesBothWays() {
		Journey journey = newJourney();
		JourneyItem item = newItem(1);

		journey.addItem(item);

		assertThat(journey.getItems()).containsExactly(item);
		assertThat(item.getJourney()).isSameAs(journey);
	}

	@Test
	@DisplayName("AC-N5 markReasonStatus(PENDING) 로 기본값 DONE 이 바뀐다")
	void marksReasonPending() {
		Journey journey = newJourney();

		journey.markReasonStatus(ReasonStatus.PENDING);

		assertThat(journey.getReasonStatus()).isEqualTo(ReasonStatus.PENDING);
	}

	@Test
	@DisplayName("AC-N5 changeStatus: 계획중 → 진행중 허용, 계획중 → 종료는 INVALID_STATUS_TRANSITION")
	void changeStatusKeepsRules() {
		Journey journey = newJourney();

		journey.changeStatus(JourneyStatus.IN_PROGRESS);

		assertThat(journey.getStatus()).isEqualTo(JourneyStatus.IN_PROGRESS);
		Journey fresh = newJourney();
		assertThatThrownBy(() -> fresh.changeStatus(JourneyStatus.COMPLETED))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.INVALID_STATUS_TRANSITION));
	}
}
