package com.npjourney.auth.service;

import static com.npjourney.auth.support.BusinessAssertions.assertBusiness;
import static com.npjourney.auth.support.BusinessAssertions.thrownBy;
import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.argThat;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.lenient;
import static org.mockito.Mockito.mockingDetails;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;

import com.npjourney.auth.dto.AuthLoginRequestDto;
import com.npjourney.auth.dto.AuthMeResponseDto;
import com.npjourney.auth.dto.AuthResponseDto;
import com.npjourney.auth.dto.AuthSignupRequestDto;
import com.npjourney.auth.security.JwtTokenProvider;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.repository.AppUserRepository;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Nested;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.password.PasswordEncoder;

@ExtendWith(MockitoExtension.class)
@DisplayName("AuthService 단위 테스트")
class AuthServiceTest {

	private static final String PASSWORD = "Passw0rd!";
	private static final String HASH = "$2a$10$abcdefghijklmnopqrstuuABCDEFGHIJKLMNOPQRSTUVWXYZ01234";
	private static final String TOKEN = "issued.access.token";
	private static final String CALLER_ID = "0b9f1c3e-6d52-4f0e-9c1a-2f6e8b7a41d3";

	@Mock
	AppUserRepository appUserRepository;
	@Mock
	PasswordEncoder passwordEncoder;
	@Mock
	JwtTokenProvider jwtTokenProvider;
	@InjectMocks
	AuthService authService;

	private static AuthSignupRequestDto signupRequest(String loginId) {
		return new AuthSignupRequestDto(loginId, PASSWORD);
	}

	/** save 든 saveAndFlush 든 받은 엔티티를 그대로 돌려준다(어느 쪽을 쓰는지는 구현이 정한다). */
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

	private void assertFlushed() {
		boolean flushed = mockingDetails(appUserRepository).getInvocations().stream()
				.anyMatch(invocation -> Set.of("flush", "saveAndFlush").contains(invocation.getMethod().getName()));
		assertThat(flushed).as("UNIQUE 위반을 서비스 메서드 안에서 잡으려면 flush 해야 한다").isTrue();
	}

	@Nested
	@DisplayName("signup: 토큰 없는 신규 가입")
	class SignupNewMember {

		@Test
		@DisplayName("AC-B1·B2 loginId 를 소문자로 정규화하고 BCrypt 해시와 새 UUID 로 회원을 저장해 응답한다")
		void createsMemberWithNormalizedLoginId() {
			given(appUserRepository.existsByLoginId("alice01")).willReturn(false);
			given(passwordEncoder.encode(PASSWORD)).willReturn(HASH);
			given(jwtTokenProvider.issue(anyString(), eq(false))).willReturn(TOKEN);
			stubPersistenceToEchoEntity();

			AuthResponseDto response = authService.signup(signupRequest("Alice01"), null);

			assertThat(persistedUsers()).hasSize(1);
			AppUser saved = persistedUsers().get(0);
			assertThat(saved.isGuest()).isFalse();
			assertThat(saved.getLoginId()).isEqualTo("alice01");
			assertThat(saved.getPasswordHash()).isEqualTo(HASH).isNotEqualTo(PASSWORD);
			assertThat(UUID.fromString(saved.getUserId()).toString()).isEqualTo(saved.getUserId());
			assertThat(response).isEqualTo(new AuthResponseDto(saved.getUserId(), false, "alice01", TOKEN));
			verify(jwtTokenProvider).issue(saved.getUserId(), false);
			assertFlushed();
		}

		@Test
		@DisplayName("AC-B2 대문자 loginId 로 중복을 검사한다(정규화된 값으로 existsByLoginId 호출)")
		void checksDuplicateWithNormalizedLoginId() {
			given(appUserRepository.existsByLoginId("alice01")).willReturn(true);

			assertBusiness(() -> authService.signup(signupRequest("ALICE01"), null), ErrorCode.DUPLICATE_LOGIN_ID);

			verify(appUserRepository).existsByLoginId("alice01");
		}

		@Test
		@DisplayName("AC-B6 loginId 가 이미 있으면 DUPLICATE_LOGIN_ID 이고 해시·저장·토큰 발급을 하지 않는다")
		void rejectsDuplicateLoginId() {
			given(appUserRepository.existsByLoginId("alice01")).willReturn(true);

			BusinessException e = thrownBy(() -> authService.signup(signupRequest("alice01"), null));

			assertThat(e.errorCode()).isEqualTo(ErrorCode.DUPLICATE_LOGIN_ID);
			assertThat(e.getMessage()).doesNotContain(PASSWORD);
			assertThat(persistedUsers()).isEmpty();
			verify(passwordEncoder, never()).encode(anyString());
			verify(jwtTokenProvider, never()).issue(anyString(), anyBoolean());
		}

		@Test
		@DisplayName("AC-B7 existsByLoginId 는 false 였지만 저장 시 UNIQUE 위반이 나면 DUPLICATE_LOGIN_ID 로 바꾼다")
		void convertsUniqueViolationOnSaveToDuplicate() {
			given(appUserRepository.existsByLoginId("alice01")).willReturn(false);
			given(passwordEncoder.encode(PASSWORD)).willReturn(HASH);
			lenient().when(appUserRepository.save(any(AppUser.class)))
					.thenThrow(new DataIntegrityViolationException("uq_app_user_login_id"));
			lenient().when(appUserRepository.saveAndFlush(any(AppUser.class)))
					.thenThrow(new DataIntegrityViolationException("uq_app_user_login_id"));
			lenient().doThrow(new DataIntegrityViolationException("uq_app_user_login_id"))
					.when(appUserRepository).flush();

			BusinessException e = thrownBy(() -> authService.signup(signupRequest("alice01"), null));

			assertThat(e.errorCode()).isEqualTo(ErrorCode.DUPLICATE_LOGIN_ID);
			assertThat(e.getMessage()).isEqualTo(ErrorCode.DUPLICATE_LOGIN_ID.defaultMessage());
			verify(jwtTokenProvider, never()).issue(anyString(), anyBoolean());
		}
	}

	@Nested
	@DisplayName("signup: 게스트 토큰으로 승격")
	class SignupUpgrade {

		@Test
		@DisplayName("AC-C1 게스트이면 같은 userId 에 loginId·해시를 채워 승격하고 새 사용자를 만들지 않는다")
		void upgradesGuestKeepingUserId() {
			AppUser guest = AppUser.createGuest(CALLER_ID);
			given(appUserRepository.findById(CALLER_ID)).willReturn(Optional.of(guest));
			given(appUserRepository.existsByLoginId("alice01")).willReturn(false);
			given(passwordEncoder.encode(PASSWORD)).willReturn(HASH);
			given(jwtTokenProvider.issue(CALLER_ID, false)).willReturn(TOKEN);
			stubPersistenceToEchoEntity();

			AuthResponseDto response = authService.signup(signupRequest("Alice01"), CALLER_ID);

			assertThat(guest.getUserId()).isEqualTo(CALLER_ID);
			assertThat(guest.isGuest()).isFalse();
			assertThat(guest.getLoginId()).isEqualTo("alice01");
			assertThat(guest.getPasswordHash()).isEqualTo(HASH);
			assertThat(persistedUsers()).allMatch(user -> user.getUserId().equals(CALLER_ID));
			assertThat(response).isEqualTo(new AuthResponseDto(CALLER_ID, false, "alice01", TOKEN));
			assertFlushed();
		}

		@Test
		@DisplayName("가정 A8·AC-C3 승격 판단은 토큰 claim 이 아니라 DB 상태 기준이다(DB 의 사용자를 조회한다)")
		void looksUpCallerInDatabase() {
			AppUser guest = AppUser.createGuest(CALLER_ID);
			given(appUserRepository.findById(CALLER_ID)).willReturn(Optional.of(guest));
			given(passwordEncoder.encode(PASSWORD)).willReturn(HASH);
			given(jwtTokenProvider.issue(CALLER_ID, false)).willReturn(TOKEN);
			stubPersistenceToEchoEntity();

			authService.signup(signupRequest("alice01"), CALLER_ID);

			verify(appUserRepository).findById(CALLER_ID);
		}

		@Test
		@DisplayName("AC-C5 이미 회원이면 FORBIDDEN(\"이미 회원으로 로그인된 상태입니다.\")이고 아무것도 바꾸지 않는다")
		void rejectsAlreadyMember() {
			AppUser member = AppUser.createMember(CALLER_ID, "existing1", HASH);
			given(appUserRepository.findById(CALLER_ID)).willReturn(Optional.of(member));

			BusinessException e = thrownBy(() -> authService.signup(signupRequest("another1"), CALLER_ID));

			assertThat(e.errorCode()).isEqualTo(ErrorCode.FORBIDDEN);
			assertThat(e.getMessage()).isEqualTo("이미 회원으로 로그인된 상태입니다.");
			assertThat(member.getLoginId()).isEqualTo("existing1");
			assertThat(member.getPasswordHash()).isEqualTo(HASH);
			assertThat(persistedUsers()).isEmpty();
			verify(passwordEncoder, never()).encode(anyString());
			verify(jwtTokenProvider, never()).issue(anyString(), anyBoolean());
		}

		@Test
		@DisplayName("AC-C6 토큰 사용자가 DB 에 없으면 USER_NOT_FOUND 이고 신규 회원을 만들지 않는다")
		void rejectsUnknownCaller() {
			given(appUserRepository.findById(CALLER_ID)).willReturn(Optional.empty());

			assertBusiness(() -> authService.signup(signupRequest("alice01"), CALLER_ID), ErrorCode.USER_NOT_FOUND);

			assertThat(persistedUsers()).isEmpty();
			verify(jwtTokenProvider, never()).issue(anyString(), anyBoolean());
		}

		@Test
		@DisplayName("AC-C4 승격 중 loginId 중복이면 DUPLICATE_LOGIN_ID 이고 게스트는 그대로다")
		void duplicateDuringUpgradeKeepsGuest() {
			AppUser guest = AppUser.createGuest(CALLER_ID);
			given(appUserRepository.findById(CALLER_ID)).willReturn(Optional.of(guest));
			given(appUserRepository.existsByLoginId("taken123")).willReturn(true);

			assertBusiness(() -> authService.signup(signupRequest("taken123"), CALLER_ID), ErrorCode.DUPLICATE_LOGIN_ID);

			assertThat(guest.isGuest()).isTrue();
			assertThat(guest.getLoginId()).isNull();
			assertThat(guest.getPasswordHash()).isNull();
		}

		@Test
		@DisplayName("AC-B7 승격 중 flush 에서 UNIQUE 위반이 나도 DUPLICATE_LOGIN_ID 로 바꾼다")
		void convertsUniqueViolationOnUpgradeFlush() {
			AppUser guest = AppUser.createGuest(CALLER_ID);
			given(appUserRepository.findById(CALLER_ID)).willReturn(Optional.of(guest));
			given(appUserRepository.existsByLoginId("alice01")).willReturn(false);
			given(passwordEncoder.encode(PASSWORD)).willReturn(HASH);
			lenient().when(appUserRepository.save(any(AppUser.class)))
					.thenThrow(new DataIntegrityViolationException("uq_app_user_login_id"));
			lenient().when(appUserRepository.saveAndFlush(any(AppUser.class)))
					.thenThrow(new DataIntegrityViolationException("uq_app_user_login_id"));
			lenient().doThrow(new DataIntegrityViolationException("uq_app_user_login_id"))
					.when(appUserRepository).flush();

			assertBusiness(() -> authService.signup(signupRequest("alice01"), CALLER_ID), ErrorCode.DUPLICATE_LOGIN_ID);

			verify(jwtTokenProvider, never()).issue(anyString(), anyBoolean());
		}

		@Test
		@DisplayName("처리 순서: 토큰 사용자 없음(404)이 loginId 중복(409)보다 먼저다")
		void notFoundComesBeforeDuplicate() {
			given(appUserRepository.findById(CALLER_ID)).willReturn(Optional.empty());
			lenient().when(appUserRepository.existsByLoginId(anyString())).thenReturn(true);

			assertBusiness(() -> authService.signup(signupRequest("alice01"), CALLER_ID), ErrorCode.USER_NOT_FOUND);
		}

		@Test
		@DisplayName("처리 순서: 이미 회원(403)이 loginId 중복(409)보다 먼저다")
		void alreadyMemberComesBeforeDuplicate() {
			given(appUserRepository.findById(CALLER_ID))
					.willReturn(Optional.of(AppUser.createMember(CALLER_ID, "existing1", HASH)));
			lenient().when(appUserRepository.existsByLoginId(anyString())).thenReturn(true);

			assertBusiness(() -> authService.signup(signupRequest("alice01"), CALLER_ID), ErrorCode.FORBIDDEN);
		}
	}

	@Nested
	@DisplayName("login")
	class Login {

		@Test
		@DisplayName("AC-D1·D2 대소문자가 다른 loginId 도 소문자로 정규화해 조회하고 일치하면 회원 토큰을 발급한다")
		void issuesMemberTokenOnMatch() {
			AppUser member = AppUser.createMember(CALLER_ID, "alice01", HASH);
			given(appUserRepository.findByLoginId("alice01")).willReturn(Optional.of(member));
			given(passwordEncoder.matches(PASSWORD, HASH)).willReturn(true);
			given(jwtTokenProvider.issue(CALLER_ID, false)).willReturn(TOKEN);

			AuthResponseDto response = authService.login(new AuthLoginRequestDto("ALICE01", PASSWORD));

			assertThat(response).isEqualTo(new AuthResponseDto(CALLER_ID, false, "alice01", TOKEN));
		}

		@Test
		@DisplayName("AC-D3 비밀번호가 틀리면 INVALID_CREDENTIALS 이고 토큰을 발급하지 않는다")
		void rejectsWrongPassword() {
			AppUser member = AppUser.createMember(CALLER_ID, "alice01", HASH);
			given(appUserRepository.findByLoginId("alice01")).willReturn(Optional.of(member));
			given(passwordEncoder.matches("wrong-Pass1", HASH)).willReturn(false);

			assertBusiness(() -> authService.login(new AuthLoginRequestDto("alice01", "wrong-Pass1")),
					ErrorCode.INVALID_CREDENTIALS);

			verify(jwtTokenProvider, never()).issue(anyString(), anyBoolean());
		}

		@Test
		@DisplayName("AC-D4 없는 아이디도 INVALID_CREDENTIALS 이다")
		void rejectsUnknownLoginId() {
			given(appUserRepository.findByLoginId("nobody01")).willReturn(Optional.empty());

			assertBusiness(() -> authService.login(new AuthLoginRequestDto("nobody01", PASSWORD)),
					ErrorCode.INVALID_CREDENTIALS);

			verify(jwtTokenProvider, never()).issue(anyString(), anyBoolean());
		}

		@Test
		@DisplayName("AC-D5 아이디가 없어도 더미 해시와 PasswordEncoder.matches 를 1회 호출한다(타이밍 완화)")
		void comparesAgainstDummyHashWhenLoginIdIsUnknown() {
			given(appUserRepository.findByLoginId("nobody01")).willReturn(Optional.empty());

			assertBusiness(() -> authService.login(new AuthLoginRequestDto("nobody01", PASSWORD)),
					ErrorCode.INVALID_CREDENTIALS);

			verify(passwordEncoder, times(1)).matches(eq(PASSWORD), argThat(hash -> hash != null && !hash.isBlank()));
		}

		@Test
		@DisplayName("AC-D4 아이디 없음과 비밀번호 틀림은 같은 코드·같은 메시지이고 입력값을 담지 않는다")
		void sameErrorForUnknownIdAndWrongPassword() {
			given(appUserRepository.findByLoginId("nobody01")).willReturn(Optional.empty());
			given(appUserRepository.findByLoginId("alice01"))
					.willReturn(Optional.of(AppUser.createMember(CALLER_ID, "alice01", HASH)));

			BusinessException unknownId = thrownBy(() -> authService.login(new AuthLoginRequestDto("nobody01", PASSWORD)));
			BusinessException wrongPassword = thrownBy(() -> authService.login(new AuthLoginRequestDto("alice01", PASSWORD)));

			assertThat(unknownId.errorCode()).isEqualTo(wrongPassword.errorCode()).isEqualTo(ErrorCode.INVALID_CREDENTIALS);
			assertThat(unknownId.getMessage()).isEqualTo(wrongPassword.getMessage())
					.isEqualTo(ErrorCode.INVALID_CREDENTIALS.defaultMessage());
			assertThat(unknownId.getMessage()).doesNotContain(PASSWORD).doesNotContain("nobody01");
		}

		@Test
		@DisplayName("AC-D6 비밀번호 해시가 없는 계정(게스트)은 로그인할 수 없고 예외 없이 INVALID_CREDENTIALS 이다")
		void guestCannotLogin() {
			given(appUserRepository.findByLoginId("guestlike")).willReturn(Optional.of(AppUser.createGuest(CALLER_ID)));

			assertBusiness(() -> authService.login(new AuthLoginRequestDto("guestlike", PASSWORD)),
					ErrorCode.INVALID_CREDENTIALS);

			verify(jwtTokenProvider, never()).issue(anyString(), anyBoolean());
		}
	}

	@Nested
	@DisplayName("me")
	class Me {

		@Test
		@DisplayName("AC-E1 회원은 userId·guest=false·loginId 를 돌려준다")
		void returnsMember() {
			given(appUserRepository.findById(CALLER_ID))
					.willReturn(Optional.of(AppUser.createMember(CALLER_ID, "alice01", HASH)));

			assertThat(authService.me(CALLER_ID)).isEqualTo(new AuthMeResponseDto(CALLER_ID, false, "alice01"));
		}

		@Test
		@DisplayName("AC-E2 게스트는 guest=true, loginId=null 이다")
		void returnsGuest() {
			given(appUserRepository.findById(CALLER_ID)).willReturn(Optional.of(AppUser.createGuest(CALLER_ID)));

			assertThat(authService.me(CALLER_ID)).isEqualTo(new AuthMeResponseDto(CALLER_ID, true, null));
		}

		@Test
		@DisplayName("AC-E6 DB 에 없는 사용자이면 USER_NOT_FOUND 이다")
		void rejectsUnknownUser() {
			given(appUserRepository.findById(CALLER_ID)).willReturn(Optional.empty());

			assertBusiness(() -> authService.me(CALLER_ID), ErrorCode.USER_NOT_FOUND);
		}
	}
}
