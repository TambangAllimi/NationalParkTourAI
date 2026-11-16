package com.npjourney.user.service;

import static com.npjourney.auth.support.BusinessAssertions.assertBusiness;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.BDDMockito.given;
import static org.mockito.BDDMockito.willThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;

import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.user.dto.UserProfileRequestDto;
import com.npjourney.user.dto.UserProfileResponseDto;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.entity.UserProfile;
import com.npjourney.user.repository.AppUserRepository;
import com.npjourney.user.repository.UserProfileRepository;
import java.time.OffsetDateTime;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InOrder;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.test.util.ReflectionTestUtils;

@ExtendWith(MockitoExtension.class)
@DisplayName("UserProfileService 단위 테스트 (Repository·CurrentUserProvider mock)")
class UserProfileServiceTest {

	private static final String USER_ID = "user-a";
	private static final OffsetDateTime UPDATED_AT = OffsetDateTime.parse("2026-10-09T10:30:00+09:00");
	private static final UserProfileResponseDto ALL_NULL = new UserProfileResponseDto(null, null, null, null, null,
			null, null);

	@Mock
	AppUserRepository appUserRepository;
	@Mock
	UserProfileRepository userProfileRepository;
	@Mock
	CurrentUserProvider currentUserProvider;

	@InjectMocks
	UserProfileService service;

	private final AppUser user = AppUser.createGuest(USER_ID);

	private UserProfile existingProfile() {
		UserProfile profile = UserProfile.create(user);
		profile.update(StaminaLevel.ACTIVE, "액티비티", "중식", TransportType.PUBLIC_TRANSPORT, "자연");
		ReflectionTestUtils.setField(profile, "userId", USER_ID);
		ReflectionTestUtils.setField(profile, "updatedAt", UPDATED_AT);
		return profile;
	}

	/** saveAndFlush 가 persist 처럼 userId·updatedAt 을 채워 같은 인스턴스를 돌려주게 한다. */
	private void givenSaveAndFlushPersists() {
		given(userProfileRepository.saveAndFlush(any(UserProfile.class))).willAnswer(invocation -> {
			UserProfile profile = invocation.getArgument(0);
			ReflectionTestUtils.setField(profile, "userId", USER_ID);
			ReflectionTestUtils.setField(profile, "updatedAt", UPDATED_AT);
			return profile;
		});
	}

	@Nested
	@DisplayName("get (USR-02)")
	class Get {

		@Test
		@DisplayName("AC-I4·I5 사용자가 없으면 USER_NOT_FOUND 이고 assertOwner·프로필 조회를 하지 않는다")
		void rejectsUnknownUser() {
			given(appUserRepository.existsById(USER_ID)).willReturn(false);

			assertBusiness(() -> service.get(USER_ID), ErrorCode.USER_NOT_FOUND);

			verify(currentUserProvider, never()).assertOwner(any());
			verifyNoInteractions(userProfileRepository);
		}

		@Test
		@DisplayName("AC-I5 존재하면 assertOwner(userId) 를 정확히 1회 호출하고 FORBIDDEN 이면 프로필 조회 없이 전파한다")
		void forbiddenPropagatesWithoutProfileLookup() {
			given(appUserRepository.existsById(USER_ID)).willReturn(true);
			willThrow(new BusinessException(ErrorCode.FORBIDDEN)).given(currentUserProvider).assertOwner(USER_ID);

			assertBusiness(() -> service.get(USER_ID), ErrorCode.FORBIDDEN);

			verify(currentUserProvider, times(1)).assertOwner(USER_ID);
			verifyNoInteractions(userProfileRepository);
		}

		@Test
		@DisplayName("AC-I2·I10 프로필 행이 없으면 7필드가 모두 null 인 응답이고 아무것도 저장하지 않는다")
		void returnsAllNullWhenNoProfile() {
			given(appUserRepository.existsById(USER_ID)).willReturn(true);
			given(userProfileRepository.findById(USER_ID)).willReturn(Optional.empty());

			UserProfileResponseDto result = service.get(USER_ID);

			assertThat(result).isEqualTo(ALL_NULL);
			verify(userProfileRepository, never()).save(any());
			verify(userProfileRepository, never()).saveAndFlush(any());
		}

		@Test
		@DisplayName("AC-I1·I10 프로필이 있으면 userId 를 포함한 7필드 값을 돌려준다")
		void returnsProfileValues() {
			given(appUserRepository.existsById(USER_ID)).willReturn(true);
			given(userProfileRepository.findById(USER_ID)).willReturn(Optional.of(existingProfile()));

			UserProfileResponseDto result = service.get(USER_ID);

			assertThat(result).isEqualTo(new UserProfileResponseDto(USER_ID, StaminaLevel.ACTIVE, "액티비티", "중식",
					TransportType.PUBLIC_TRANSPORT, "자연", UPDATED_AT));
		}

		@Test
		@DisplayName("AC-I5 존재 확인 → assertOwner → 프로필 조회 순서")
		void order() {
			given(appUserRepository.existsById(USER_ID)).willReturn(true);
			given(userProfileRepository.findById(USER_ID)).willReturn(Optional.empty());

			service.get(USER_ID);

			InOrder order = inOrder(appUserRepository, currentUserProvider, userProfileRepository);
			order.verify(appUserRepository).existsById(USER_ID);
			order.verify(currentUserProvider).assertOwner(USER_ID);
			order.verify(userProfileRepository).findById(USER_ID);
		}
	}

	@Nested
	@DisplayName("upsert (USR-03)")
	class Upsert {

		private final UserProfileRequestDto full = new UserProfileRequestDto(StaminaLevel.LIGHT, "힐링,사진", "한식",
				TransportType.PRIVATE_CAR, "역사,문화,사진");

		@Test
		@DisplayName("AC-J14 AppUser 가 없으면 USER_NOT_FOUND 이고 저장하지 않으며 assertOwner 도 호출하지 않는다")
		void rejectsUnknownUser() {
			given(appUserRepository.findById(USER_ID)).willReturn(Optional.empty());

			assertBusiness(() -> service.upsert(USER_ID, full), ErrorCode.USER_NOT_FOUND);

			verify(currentUserProvider, never()).assertOwner(any());
			verify(userProfileRepository, never()).saveAndFlush(any());
			verify(userProfileRepository, never()).save(any());
		}

		@Test
		@DisplayName("AC-J14 assertOwner 가 FORBIDDEN 이면 저장하지 않는다")
		void forbiddenDoesNotSave() {
			given(appUserRepository.findById(USER_ID)).willReturn(Optional.of(user));
			willThrow(new BusinessException(ErrorCode.FORBIDDEN)).given(currentUserProvider).assertOwner(USER_ID);

			assertBusiness(() -> service.upsert(USER_ID, full), ErrorCode.FORBIDDEN);

			verify(userProfileRepository, never()).saveAndFlush(any());
			verify(userProfileRepository, never()).save(any());
		}

		@Test
		@DisplayName("AC-J14 assertOwner 는 AppUser 조회 뒤에 호출된다")
		void ownershipCheckedAfterUserLookup() {
			given(appUserRepository.findById(USER_ID)).willReturn(Optional.of(user));
			given(userProfileRepository.findById(USER_ID)).willReturn(Optional.empty());
			givenSaveAndFlushPersists();

			service.upsert(USER_ID, full);

			InOrder order = inOrder(appUserRepository, currentUserProvider, userProfileRepository);
			order.verify(appUserRepository).findById(USER_ID);
			order.verify(currentUserProvider, times(1)).assertOwner(USER_ID);
			order.verify(userProfileRepository).saveAndFlush(any(UserProfile.class));
		}

		@Test
		@DisplayName("AC-J1·J14 행이 없으면 새 프로필(소유 user)을 만들어 5필드를 채우고 saveAndFlush 한 뒤 그 반환값으로 응답한다")
		void createsNewProfile() {
			given(appUserRepository.findById(USER_ID)).willReturn(Optional.of(user));
			given(userProfileRepository.findById(USER_ID)).willReturn(Optional.empty());
			givenSaveAndFlushPersists();

			UserProfileResponseDto result = service.upsert(USER_ID, full);

			ArgumentCaptor<UserProfile> captor = ArgumentCaptor.forClass(UserProfile.class);
			verify(userProfileRepository, times(1)).saveAndFlush(captor.capture());
			UserProfile saved = captor.getValue();
			assertThat(saved.getUser()).isSameAs(user);
			assertThat(saved.getStaminaLevel()).isEqualTo(StaminaLevel.LIGHT);
			assertThat(saved.getTravelStyle()).isEqualTo("힐링,사진");
			assertThat(saved.getFoodPref()).isEqualTo("한식");
			assertThat(saved.getMobilityPref()).isEqualTo(TransportType.PRIVATE_CAR);
			assertThat(saved.getInterests()).isEqualTo("역사,문화,사진");
			assertThat(result).isEqualTo(new UserProfileResponseDto(USER_ID, StaminaLevel.LIGHT, "힐링,사진", "한식",
					TransportType.PRIVATE_CAR, "역사,문화,사진", UPDATED_AT));
		}

		@Test
		@DisplayName("AC-J2·J14 행이 있으면 새 객체를 만들지 않고 기존 엔티티를 갱신해 saveAndFlush 한다")
		void updatesExistingProfileInPlace() {
			UserProfile existing = existingProfile();
			given(appUserRepository.findById(USER_ID)).willReturn(Optional.of(user));
			given(userProfileRepository.findById(USER_ID)).willReturn(Optional.of(existing));
			givenSaveAndFlushPersists();

			UserProfileResponseDto result = service.upsert(USER_ID, full);

			ArgumentCaptor<UserProfile> captor = ArgumentCaptor.forClass(UserProfile.class);
			verify(userProfileRepository, times(1)).saveAndFlush(captor.capture());
			assertThat(captor.getValue()).isSameAs(existing);
			assertThat(existing.getStaminaLevel()).isEqualTo(StaminaLevel.LIGHT);
			assertThat(result.staminaLevel()).isEqualTo(StaminaLevel.LIGHT);
			assertThat(result.userId()).isEqualTo(USER_ID);
		}

		@Test
		@DisplayName("AC-J3 전체 교체: 요청에 없는(null) 필드는 기존 값을 지우고 null 로 저장한다")
		void replacesAllFiveFields() {
			UserProfile existing = existingProfile();
			given(appUserRepository.findById(USER_ID)).willReturn(Optional.of(user));
			given(userProfileRepository.findById(USER_ID)).willReturn(Optional.of(existing));
			givenSaveAndFlushPersists();

			UserProfileResponseDto result = service.upsert(USER_ID,
					new UserProfileRequestDto(null, null, "한식", null, null));

			assertThat(existing.getStaminaLevel()).isNull();
			assertThat(existing.getTravelStyle()).isNull();
			assertThat(existing.getFoodPref()).isEqualTo("한식");
			assertThat(existing.getMobilityPref()).isNull();
			assertThat(existing.getInterests()).isNull();
			assertThat(result).isEqualTo(new UserProfileResponseDto(USER_ID, null, null, "한식", null, null, UPDATED_AT));
		}

		@Test
		@DisplayName("AC-J3 5필드가 모두 null 인 요청({})도 저장하고 행을 삭제하지 않는다")
		void emptyRequestKeepsRow() {
			UserProfile existing = existingProfile();
			given(appUserRepository.findById(USER_ID)).willReturn(Optional.of(existing.getUser()));
			given(userProfileRepository.findById(USER_ID)).willReturn(Optional.of(existing));
			givenSaveAndFlushPersists();

			service.upsert(USER_ID, new UserProfileRequestDto(null, null, null, null, null));

			assertThat(existing.getStaminaLevel()).isNull();
			assertThat(existing.getInterests()).isNull();
			verify(userProfileRepository, times(1)).saveAndFlush(existing);
			verify(userProfileRepository, never()).delete(any());
			verify(userProfileRepository, never()).deleteById(any());
		}

		@Test
		@DisplayName("AC-J11 자유 텍스트는 검증·정규화 없이 그대로 저장한다")
		void storesFreeTextAsIs() {
			given(appUserRepository.findById(USER_ID)).willReturn(Optional.of(user));
			given(userProfileRepository.findById(USER_ID)).willReturn(Optional.empty());
			givenSaveAndFlushPersists();
			String longText = "가".repeat(5000);

			UserProfileResponseDto result = service.upsert(USER_ID,
					new UserProfileRequestDto(null, "힐링, 사진 ", longText, null, " 역사 "));

			assertThat(result.travelStyle()).isEqualTo("힐링, 사진 ");
			assertThat(result.foodPref()).isEqualTo(longText);
			assertThat(result.interests()).isEqualTo(" 역사 ");
		}
	}
}
