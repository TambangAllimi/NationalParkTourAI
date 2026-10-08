package com.npjourney.journey.service;

import static com.npjourney.auth.support.BusinessAssertions.assertBusiness;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.journey.dto.JourneyResponseDto;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.session.service.SessionConditionService;
import java.lang.reflect.Constructor;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("StubJourneyService 단위 테스트 (SessionConditionService mock)")
class StubJourneyServiceTest {

	private static final String SESSION_ID = "session-1";

	@Mock
	SessionConditionService sessionConditionService;

	@InjectMocks
	StubJourneyService service;

	@Test
	@DisplayName("AC-F1·F10 본인 세션이면 getOwnedSession 을 1회 호출하고 StubJourneyFactory 의 고정 응답을 돌려준다")
	void returnsFixedStub() {
		given(sessionConditionService.getOwnedSession(SESSION_ID))
				.willReturn(SessionCondition.create(SESSION_ID, null));

		JourneyResponseDto result = service.create(SESSION_ID);

		assertThat(result).isEqualTo(StubJourneyFactory.naejangsanDayTrip());
		verify(sessionConditionService, times(1)).getOwnedSession(SESSION_ID);
	}

	@Test
	@DisplayName("AC-F8·F10 getOwnedSession 이 SESSION_NOT_FOUND 를 던지면 그대로 전파한다")
	void propagatesSessionNotFound() {
		given(sessionConditionService.getOwnedSession(SESSION_ID))
				.willThrow(new BusinessException(ErrorCode.SESSION_NOT_FOUND));

		assertBusiness(() -> service.create(SESSION_ID), ErrorCode.SESSION_NOT_FOUND);

		verify(sessionConditionService, times(1)).getOwnedSession(SESSION_ID);
	}

	@Test
	@DisplayName("AC-F9·F10 getOwnedSession 이 FORBIDDEN 을 던지면 그대로 전파한다")
	void propagatesForbidden() {
		given(sessionConditionService.getOwnedSession(SESSION_ID))
				.willThrow(new BusinessException(ErrorCode.FORBIDDEN));

		assertBusiness(() -> service.create(SESSION_ID), ErrorCode.FORBIDDEN);

		verify(sessionConditionService, times(1)).getOwnedSession(SESSION_ID);
	}

	@Test
	@DisplayName("AC-F10 StubJourneyService 는 Repository 를 주입받지 않는다(생성자 인자는 SessionConditionService 하나)")
	void dependsOnlyOnSessionConditionService() {
		Constructor<?>[] constructors = StubJourneyService.class.getDeclaredConstructors();

		assertThat(constructors).hasSize(1);
		assertThat(constructors[0].getParameterTypes()).containsExactly(SessionConditionService.class);
	}
}
