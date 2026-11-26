package com.npjourney.session.dto;

import static com.npjourney.session.support.SessionFixtures.emptyRequest;
import static com.npjourney.session.support.SessionFixtures.fullRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.mock;

import com.npjourney.common.enums.RestLevel;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.theme.entity.ThemeCard;
import com.npjourney.user.entity.AppUser;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.test.util.ReflectionTestUtils;

@DisplayName("SessionConditionResponseDto.from (엔티티 → 응답 변환, 순수 단위)")
class SessionConditionResponseDtoTest {

	private static final String SESSION_ID = "session-dto-1";

	@Test
	@DisplayName("모든 폼 값을 같은 이름의 필드로 옮기고 themeId 는 테마 식별자다 (계약 예시와 같은 값)")
	void mapsAllFields() {
		ThemeCard theme = mock(ThemeCard.class);
		given(theme.getThemeId()).willReturn(1L);
		SessionConditionRequestDto form = fullRequest(1L);
		SessionCondition session = SessionCondition.create(SESSION_ID, AppUser.createGuest("owner"));
		session.applyForm(form, theme);

		SessionConditionResponseDto dto = SessionConditionResponseDto.from(session);

		SessionConditionResponseDto expected = new SessionConditionResponseDto(SESSION_ID, 1L, form.region(),
				form.purpose(), form.companion(), form.foodPref(), form.date(), form.durationType(),
				form.departurePoint(), form.departureLat(), form.departureLng(), form.availableTimeStart(),
				form.availableTimeEnd(), form.transport(), form.maxWalkLevel(), null, null);
		assertThat(dto).isEqualTo(expected);
	}

	@Test
	@DisplayName("테마·출발 좌표가 없으면 themeId·departureLat·departureLng 가 null 이다 (빈 세션)")
	void mapsEmptySession() {
		SessionCondition session = SessionCondition.create(SESSION_ID, null);
		session.applyForm(emptyRequest(), null);

		SessionConditionResponseDto dto = SessionConditionResponseDto.from(session);

		assertThat(dto.sessionId()).isEqualTo(SESSION_ID);
		assertThat(dto).hasAllNullFieldsOrPropertiesExcept("sessionId");
	}

	@Test
	@DisplayName("applyForm 전(create 만 한) 세션도 변환된다: departure 가 null 이면 좌표 null")
	void mapsFreshSession() {
		SessionConditionResponseDto dto = SessionConditionResponseDto.from(SessionCondition.create(SESSION_ID, null));

		assertThat(dto).hasAllNullFieldsOrPropertiesExcept("sessionId");
	}

	@Test
	@DisplayName("보완 값 travelStyle·restLevel 이 있으면 그대로 옮기고 refineText 는 응답에 없다")
	void mapsRefinedValues() {
		SessionCondition session = SessionCondition.create(SESSION_ID, null);
		// SES-02 도메인 메서드가 아직 없으므로 보완 값만 리플렉션으로 준비한다.
		ReflectionTestUtils.setField(session, "travelStyle", "여유롭게");
		ReflectionTestUtils.setField(session, "restLevel", RestLevel.BASIC);

		SessionConditionResponseDto dto = SessionConditionResponseDto.from(session);

		assertThat(dto.travelStyle()).isEqualTo("여유롭게");
		assertThat(dto.restLevel()).isEqualTo(RestLevel.BASIC);
	}
}
