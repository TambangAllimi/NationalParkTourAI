package com.npjourney.user.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.verify;

import com.npjourney.auth.security.JwtTokenProvider;
import com.npjourney.user.dto.GuestSessionResponseDto;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.repository.AppUserRepository;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

@ExtendWith(MockitoExtension.class)
@DisplayName("UserService 단위 테스트(USR-01 게스트 발급)")
class UserServiceTest {

	@Mock
	AppUserRepository appUserRepository;
	@Mock
	JwtTokenProvider jwtTokenProvider;
	@InjectMocks
	UserService userService;

	private void stubPersistenceToEchoEntity() {
		lenient().when(appUserRepository.save(any(AppUser.class))).then(returnsFirstArg());
		lenient().when(appUserRepository.saveAndFlush(any(AppUser.class))).then(returnsFirstArg());
	}

	private List<AppUser> persistedUsers() {
		return mockingDetails(appUserRepository).getInvocations().stream()
				.filter(invocation -> Set.of("save", "saveAndFlush").contains(invocation.getMethod().getName()))
				.map(invocation -> (AppUser) invocation.getArgument(0))
				.toList();
	}

	@Test
	@DisplayName("AC-A1·A2 UUID userId 의 게스트를 저장하고 게스트 토큰(guest=true)을 발급해 돌려준다")
	void createsGuestAndIssuesToken() {
		given(jwtTokenProvider.issue(anyString(), eq(true))).willReturn("guest.access.token");
		stubPersistenceToEchoEntity();

		GuestSessionResponseDto response = userService.createGuest();

		assertThat(persistedUsers()).hasSize(1);
		AppUser saved = persistedUsers().get(0);
		assertThat(saved.isGuest()).isTrue();
		assertThat(saved.getLoginId()).isNull();
		assertThat(saved.getPasswordHash()).isNull();
		assertThat(UUID.fromString(saved.getUserId()).toString()).isEqualTo(saved.getUserId());
		assertThat(response).isEqualTo(new GuestSessionResponseDto(saved.getUserId(), true, "guest.access.token"));
		verify(jwtTokenProvider).issue(saved.getUserId(), true);
	}

	@Test
	@DisplayName("AC-A3 호출할 때마다 새 userId 의 새 사용자를 만든다(멱등 아님)")
	void createsNewUserEveryTime() {
		given(jwtTokenProvider.issue(anyString(), eq(true))).willReturn("t1", "t2");
		stubPersistenceToEchoEntity();

		GuestSessionResponseDto first = userService.createGuest();
		GuestSessionResponseDto second = userService.createGuest();

		assertThat(first.userId()).isNotEqualTo(second.userId());
		assertThat(first.accessToken()).isNotEqualTo(second.accessToken());
		assertThat(persistedUsers()).hasSize(2);
	}
}
