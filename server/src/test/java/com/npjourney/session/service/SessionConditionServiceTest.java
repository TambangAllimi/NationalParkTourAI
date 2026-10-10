package com.npjourney.session.service;

import static com.npjourney.auth.support.BusinessAssertions.assertBusiness;
import static com.npjourney.session.support.SessionFixtures.emptyRequest;
import static com.npjourney.session.support.SessionFixtures.fullRequest;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUser;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.record.repository.EventLogRepository;
import com.npjourney.session.dto.SessionConditionResponseDto;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.session.repository.SessionConditionRepository;
import com.npjourney.theme.entity.ThemeCard;
import com.npjourney.theme.repository.ThemeCardRepository;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.repository.AppUserRepository;
import com.npjourney.user.repository.UserProfileRepository;
import java.util.Optional;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("SessionConditionService 단위 테스트 (Repository·CurrentUserProvider mock)")
class SessionConditionServiceTest {

	private static final String USER_ID = "user-a";
	private static final String SESSION_ID = "session-1";

	@Mock
	SessionConditionRepository sessionConditionRepository;
	@Mock
	AppUserRepository appUserRepository;
	@Mock
	ThemeCardRepository themeCardRepository;
	@Mock
	CurrentUserProvider currentUserProvider;
	@Mock
	UserProfileRepository userProfileRepository;
	@Mock
	EventLogRepository eventLogRepository;

	@InjectMocks
	SessionConditionService service;

	private final AppUser user = AppUser.createGuest(USER_ID);

	private void givenCurrentUserExists() {
		given(currentUserProvider.require()).willReturn(new CurrentUser(USER_ID, true));
		given(appUserRepository.findById(USER_ID)).willReturn(Optional.of(user));
	}

	private void givenSaveReturnsArgument() {
		given(sessionConditionRepository.save(any(SessionCondition.class)))
				.willAnswer(invocation -> invocation.getArgument(0));
	}

	private ThemeCard themeWithId(long themeId) {
		ThemeCard theme = mock(ThemeCard.class);
		given(theme.getThemeId()).willReturn(themeId);
		return theme;
	}

	private SessionCondition savedSession() {
		ArgumentCaptor<SessionCondition> captor = ArgumentCaptor.forClass(SessionCondition.class);
		verify(sessionConditionRepository).save(captor.capture());
		return captor.getValue();
	}

	@Nested
	@DisplayName("saveForm (SES-01)")
	class SaveForm {

		@Test
		@DisplayName("AC-A1·A3 토큰 사용자를 소유자로, 조회한 테마와 폼 값으로 새 세션을 저장하고 응답 DTO 를 돌려준다")
		void savesFormWithThemeAndOwner() {
			givenCurrentUserExists();
			ThemeCard theme = themeWithId(7L);
			given(themeCardRepository.findById(7L)).willReturn(Optional.of(theme));
			givenSaveReturnsArgument();

			SessionConditionResponseDto result = service.saveForm(fullRequest(7L));

			SessionCondition saved = savedSession();
			assertThat(saved.getUser()).isSameAs(user);
			assertThat(saved.getTheme()).isSameAs(theme);
			assertThat(saved.getRegion()).isEqualTo(ParkName.NAEJANGSAN);
			assertThat(saved.getDeparture()).isEqualTo(new GeoPoint(35.847, 127.13));
			assertThat(saved.getTravelStyle()).isNull();
			assertThat(saved.getRestLevel()).isNull();
			assertThat(saved.getRefineText()).isNull();
			assertThat(result.sessionId()).isEqualTo(saved.getSessionId());
			assertThat(result.themeId()).isEqualTo(7L);
			assertThat(result.region()).isEqualTo(ParkName.NAEJANGSAN);
			assertThat(result.purpose()).isEqualTo("단풍 구경");
		}

		@Test
		@DisplayName("AC-A2 sessionId 는 서버가 발급한 UUID 이고 호출마다 다르다")
		void issuesFreshUuidEachTime() {
			givenCurrentUserExists();
			givenSaveReturnsArgument();

			String first = service.saveForm(emptyRequest()).sessionId();
			String second = service.saveForm(emptyRequest()).sessionId();

			assertThatCode(() -> UUID.fromString(first)).doesNotThrowAnyException();
			assertThatCode(() -> UUID.fromString(second)).doesNotThrowAnyException();
			assertThat(first).isNotEqualTo(second);
			verify(sessionConditionRepository, times(2)).save(any(SessionCondition.class));
		}

		@Test
		@DisplayName("Repository.save 의 반환값(관리 상태 인스턴스)으로 응답을 만든다")
		void buildsResponseFromSaveReturnValue() {
			givenCurrentUserExists();
			SessionCondition managed = SessionCondition.create("managed-id", user);
			managed.applyForm(fullRequest(null), null);
			given(sessionConditionRepository.save(any(SessionCondition.class))).willReturn(managed);

			SessionConditionResponseDto result = service.saveForm(fullRequest(null));

			assertThat(result.sessionId()).isEqualTo("managed-id");
		}

		@Test
		@DisplayName("AC-A5 themeId 가 null 이면 테마를 조회하지 않고 theme 없이 저장한다")
		void skipsThemeLookupWhenThemeIdIsNull() {
			givenCurrentUserExists();
			givenSaveReturnsArgument();

			SessionConditionResponseDto result = service.saveForm(fullRequest(null));

			verifyNoInteractions(themeCardRepository);
			assertThat(savedSession().getTheme()).isNull();
			assertThat(result.themeId()).isNull();
		}

		@Test
		@DisplayName("AC-B4 빈 폼({})도 저장하며 소유자만 채워진다")
		void savesEmptyForm() {
			givenCurrentUserExists();
			givenSaveReturnsArgument();

			SessionConditionResponseDto result = service.saveForm(emptyRequest());

			SessionCondition saved = savedSession();
			assertThat(saved.getUser()).isSameAs(user);
			assertThat(saved.getRegion()).isNull();
			assertThat(saved.getDeparture()).isNull();
			assertThat(result).hasAllNullFieldsOrPropertiesExcept("sessionId");
		}

		@Test
		@DisplayName("AC-C1·C4 없는 themeId 면 THEME_NOT_FOUND 이고 저장하지 않는다")
		void rejectsUnknownTheme() {
			givenCurrentUserExists();
			given(themeCardRepository.findById(Long.MAX_VALUE)).willReturn(Optional.empty());

			assertBusiness(() -> service.saveForm(fullRequest(Long.MAX_VALUE)), ErrorCode.THEME_NOT_FOUND);

			verify(sessionConditionRepository, never()).save(any());
		}

		@Test
		@DisplayName("AC-C2·C3·C4 토큰 사용자 행이 없으면 USER_NOT_FOUND 이고 테마 조회·저장을 하지 않는다")
		void rejectsUnknownUserBeforeTheme() {
			given(currentUserProvider.require()).willReturn(new CurrentUser(USER_ID, true));
			given(appUserRepository.findById(USER_ID)).willReturn(Optional.empty());

			assertBusiness(() -> service.saveForm(fullRequest(Long.MAX_VALUE)), ErrorCode.USER_NOT_FOUND);

			verifyNoInteractions(themeCardRepository);
			verify(sessionConditionRepository, never()).save(any());
		}

		@Test
		@DisplayName("인증되지 않은 상태(require 가 UNAUTHORIZED)면 그대로 전파하고 아무것도 조회·저장하지 않는다")
		void propagatesUnauthorized() {
			given(currentUserProvider.require()).willThrow(new BusinessException(ErrorCode.UNAUTHORIZED));

			assertBusiness(() -> service.saveForm(emptyRequest()), ErrorCode.UNAUTHORIZED);

			verifyNoInteractions(appUserRepository, themeCardRepository, sessionConditionRepository);
		}
	}

	@Nested
	@DisplayName("get / getOwnedSession (SES-03, JRN-01 공용)")
	class GetOwned {

		@Test
		@DisplayName("AC-D1 본인 세션이면 assertOwner(소유자) 를 1회 호출하고 DTO 로 돌려준다")
		void returnsOwnedSession() {
			SessionCondition session = SessionCondition.create(SESSION_ID, user);
			session.applyForm(fullRequest(null), null);
			given(sessionConditionRepository.findById(SESSION_ID)).willReturn(Optional.of(session));

			SessionConditionResponseDto result = service.get(SESSION_ID);

			verify(currentUserProvider, times(1)).assertOwner(USER_ID);
			assertThat(result.sessionId()).isEqualTo(SESSION_ID);
			assertThat(result.region()).isEqualTo(ParkName.NAEJANGSAN);
			assertThat(result.availableTimeStart()).isEqualTo(fullRequest(null).availableTimeStart());
		}

		@Test
		@DisplayName("AC-D3·D6 세션이 없으면 SESSION_NOT_FOUND 이고 assertOwner 를 호출하지 않는다")
		void rejectsMissingSessionBeforeOwnership() {
			given(sessionConditionRepository.findById(SESSION_ID)).willReturn(Optional.empty());

			assertBusiness(() -> service.get(SESSION_ID), ErrorCode.SESSION_NOT_FOUND);

			verify(currentUserProvider, never()).assertOwner(any());
		}

		@Test
		@DisplayName("AC-D4·D6 assertOwner 가 FORBIDDEN 을 던지면 그대로 전파한다")
		void propagatesForbidden() {
			given(sessionConditionRepository.findById(SESSION_ID))
					.willReturn(Optional.of(SessionCondition.create(SESSION_ID, AppUser.createGuest("other"))));
			willThrow(new BusinessException(ErrorCode.FORBIDDEN)).given(currentUserProvider).assertOwner("other");

			assertBusiness(() -> service.get(SESSION_ID), ErrorCode.FORBIDDEN);

			verify(currentUserProvider, times(1)).assertOwner("other");
		}

		@Test
		@DisplayName("AC-D5 소유자가 NULL 인 세션은 assertOwner(null) 로 검사한다(구현체가 403)")
		void checksNullOwner() {
			given(sessionConditionRepository.findById(SESSION_ID))
					.willReturn(Optional.of(SessionCondition.create(SESSION_ID, null)));
			willThrow(new BusinessException(ErrorCode.FORBIDDEN)).given(currentUserProvider).assertOwner(null);

			assertBusiness(() -> service.get(SESSION_ID), ErrorCode.FORBIDDEN);

			verify(currentUserProvider, times(1)).assertOwner(null);
		}

		@Test
		@DisplayName("getOwnedSession 은 소유권 확인 후 조회한 엔티티 자체를 돌려준다")
		void getOwnedSessionReturnsEntity() {
			SessionCondition session = SessionCondition.create(SESSION_ID, user);
			given(sessionConditionRepository.findById(SESSION_ID)).willReturn(Optional.of(session));

			SessionCondition result = service.getOwnedSession(SESSION_ID);

			assertThat(result).isSameAs(session);
			verify(currentUserProvider, times(1)).assertOwner(USER_ID);
		}

		@Test
		@DisplayName("getOwnedSession: 소유자 NULL 이면 assertOwner(null), 없으면 SESSION_NOT_FOUND")
		void getOwnedSessionBranches() {
			given(sessionConditionRepository.findById("missing")).willReturn(Optional.empty());
			given(sessionConditionRepository.findById("orphan"))
					.willReturn(Optional.of(SessionCondition.create("orphan", null)));
			willThrow(new BusinessException(ErrorCode.FORBIDDEN)).given(currentUserProvider).assertOwner(null);

			assertBusiness(() -> service.getOwnedSession("missing"), ErrorCode.SESSION_NOT_FOUND);
			assertBusiness(() -> service.getOwnedSession("orphan"), ErrorCode.FORBIDDEN);

			verify(currentUserProvider, times(1)).assertOwner(null);
			verify(sessionConditionRepository, never()).save(any());
		}
	}
}
