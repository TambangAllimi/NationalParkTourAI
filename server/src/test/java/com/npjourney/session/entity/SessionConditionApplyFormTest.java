package com.npjourney.session.entity;

import static com.npjourney.session.support.SessionFixtures.emptyRequest;
import static com.npjourney.session.support.SessionFixtures.fullRequest;
import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.session.dto.SessionConditionRequestDto;
import com.npjourney.theme.entity.ThemeCard;
import com.npjourney.user.entity.AppUser;
import java.lang.reflect.Method;
import java.lang.reflect.Modifier;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

@DisplayName("SessionCondition.applyForm (도메인 메서드, 순수 단위)")
class SessionConditionApplyFormTest {

	private static final String SESSION_ID = "session-apply-1";

	private final AppUser owner = AppUser.createGuest("owner-user-id");
	private final ThemeCard theme = ThemeCard.create("단풍 테마", ParkName.NAEJANGSAN, null, null, null, 0);

	private static SessionConditionRequestDto withDeparture(Double lat, Double lng) {
		return new SessionConditionRequestDto(null, null, null, null, null, null, null, null, lat, lng, null, null,
				null, null);
	}

	@Test
	@DisplayName("AC-G1 14필드 DTO + 테마로 applyForm 하면 getter 가 DTO 값과 같고 sessionId·user 는 그대로다")
	void appliesAllFormValues() {
		SessionCondition session = SessionCondition.create(SESSION_ID, owner);

		session.applyForm(fullRequest(1L), theme);

		assertThat(session.getSessionId()).isEqualTo(SESSION_ID);
		assertThat(session.getUser()).isSameAs(owner);
		assertThat(session.getTheme()).isSameAs(theme);
		assertThat(session.getRegion()).isEqualTo(ParkName.NAEJANGSAN);
		assertThat(session.getPurpose()).isEqualTo("단풍 구경");
		assertThat(session.getCompanion()).isEqualTo("부모님");
		assertThat(session.getFoodPref()).isEqualTo("한식");
		assertThat(session.getDate()).isEqualTo(LocalDate.of(2026, 10, 17));
		assertThat(session.getDurationType()).isEqualTo(DurationType.DAY_TRIP);
		assertThat(session.getDeparturePoint()).isEqualTo("전주시 덕진구");
		assertThat(session.getDeparture()).isEqualTo(new GeoPoint(35.847, 127.13));
		assertThat(session.getAvailableTimeStart()).isEqualTo(LocalTime.of(8, 0));
		assertThat(session.getAvailableTimeEnd()).isEqualTo(LocalTime.of(18, 0));
		assertThat(session.getTransport()).isEqualTo(TransportType.PRIVATE_CAR);
		assertThat(session.getMaxWalkLevel()).isEqualTo(WalkLevel.NORMAL);
	}

	@Test
	@DisplayName("AC-G2 lat·lng 둘 다 null 이면 departure 는 null")
	void departureIsNullWhenBothCoordinatesAreNull() {
		SessionCondition session = SessionCondition.create(SESSION_ID, owner);

		session.applyForm(withDeparture(null, null), null);

		assertThat(session.getDeparture()).isNull();
	}

	@Test
	@DisplayName("AC-G2 lat 만 값이 있으면 GeoPoint(lat, null) 로 그대로 저장한다")
	void keepsLatitudeOnly() {
		SessionCondition session = SessionCondition.create(SESSION_ID, owner);

		session.applyForm(withDeparture(35.5, null), null);

		assertThat(session.getDeparture()).isEqualTo(new GeoPoint(35.5, null));
	}

	@Test
	@DisplayName("AC-G2 lng 만 값이 있으면 GeoPoint(null, lng) 로 그대로 저장한다")
	void keepsLongitudeOnly() {
		SessionCondition session = SessionCondition.create(SESSION_ID, owner);

		session.applyForm(withDeparture(null, 126.9), null);

		assertThat(session.getDeparture()).isEqualTo(new GeoPoint(null, 126.9));
	}

	@Test
	@DisplayName("AC-G3 이미 있는 travelStyle·restLevel·refineText 는 applyForm 후에도 바뀌지 않는다")
	void preservesRefinedValues() {
		SessionCondition session = SessionCondition.create(SESSION_ID, owner);
		// 보완 값을 넣는 도메인 메서드(SES-02)는 아직 없으므로 사전 상태만 리플렉션으로 준비한다.
		ReflectionTestUtils.setField(session, "travelStyle", "여유롭게");
		ReflectionTestUtils.setField(session, "restLevel", RestLevel.OFTEN);
		ReflectionTestUtils.setField(session, "refineText", "천천히 걷고 싶어요");

		session.applyForm(fullRequest(null), null);

		assertThat(session.getTravelStyle()).isEqualTo("여유롭게");
		assertThat(session.getRestLevel()).isEqualTo(RestLevel.OFTEN);
		assertThat(session.getRefineText()).isEqualTo("천천히 걷고 싶어요");
	}

	@Test
	@DisplayName("AC-G4 값이 있던 필드에 모든 값이 null 인 DTO 로 applyForm 하면 전부 null 이 된다(테마 포함)")
	void overwritesWithNulls() {
		SessionCondition session = SessionCondition.create(SESSION_ID, owner);
		session.applyForm(fullRequest(1L), theme);

		session.applyForm(emptyRequest(), null);

		assertThat(session.getTheme()).isNull();
		assertThat(session.getRegion()).isNull();
		assertThat(session.getPurpose()).isNull();
		assertThat(session.getCompanion()).isNull();
		assertThat(session.getFoodPref()).isNull();
		assertThat(session.getDate()).isNull();
		assertThat(session.getDurationType()).isNull();
		assertThat(session.getDeparturePoint()).isNull();
		assertThat(session.getDeparture()).isNull();
		assertThat(session.getAvailableTimeStart()).isNull();
		assertThat(session.getAvailableTimeEnd()).isNull();
		assertThat(session.getTransport()).isNull();
		assertThat(session.getMaxWalkLevel()).isNull();
		assertThat(session.getSessionId()).isEqualTo(SESSION_ID);
		assertThat(session.getUser()).isSameAs(owner);
	}

	@Test
	@DisplayName("AC-G4 applyForm 은 form.themeId 를 읽지 않고 theme 인자만 따른다(themeId 가 있어도 인자가 null 이면 null)")
	void themeFollowsArgumentOnly() {
		SessionCondition session = SessionCondition.create(SESSION_ID, owner);

		session.applyForm(fullRequest(99L), null);

		assertThat(session.getTheme()).isNull();
	}

	@Test
	@DisplayName("AC-G5 SessionCondition 에는 set 으로 시작하는 public 메서드가 없다")
	void hasNoPublicSetter() {
		Method[] setters = Arrays.stream(SessionCondition.class.getMethods())
				.filter(method -> method.getName().startsWith("set"))
				.filter(method -> Modifier.isPublic(method.getModifiers()))
				.toArray(Method[]::new);

		assertThat(setters).isEmpty();
	}
}
