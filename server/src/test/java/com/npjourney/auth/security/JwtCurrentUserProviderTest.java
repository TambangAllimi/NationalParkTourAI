package com.npjourney.auth.security;

import static com.npjourney.auth.support.BusinessAssertions.assertBusiness;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;

import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUser;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.authentication.AnonymousAuthenticationToken;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.AuthorityUtils;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;

@DisplayName("JwtCurrentUserProvider: SecurityContext 의 JWT 를 CurrentUser 로 바꾼다")
class JwtCurrentUserProviderTest {

	private final JwtCurrentUserProvider provider = new JwtCurrentUserProvider();

	@AfterEach
	void clearSecurityContext() {
		SecurityContextHolder.clearContext();
	}

	private static Jwt.Builder jwtBuilder() {
		return Jwt.withTokenValue("token-value").header("alg", "HS256");
	}

	private static void authenticateWith(Jwt jwt) {
		SecurityContextHolder.getContext().setAuthentication(new JwtAuthenticationToken(jwt));
	}

	@Test
	@DisplayName("AC-F9 JwtAuthenticationToken 의 sub·guest 를 CurrentUser 로 돌려준다(게스트)")
	void requireReturnsGuestUser() {
		authenticateWith(jwtBuilder().subject("user-1").claim("guest", true).build());

		assertThat(provider.require()).isEqualTo(new CurrentUser("user-1", true));
	}

	@Test
	@DisplayName("AC-F9 회원 토큰은 guest=false 인 CurrentUser 가 된다")
	void requireReturnsMemberUser() {
		authenticateWith(jwtBuilder().subject("user-2").claim("guest", false).build());

		assertThat(provider.require()).isEqualTo(new CurrentUser("user-2", false));
	}

	@Test
	@DisplayName("AC-F9 인증 정보가 없으면 UNAUTHORIZED 이다")
	void requireWithoutAuthenticationIsUnauthorized() {
		assertBusiness(provider::require, ErrorCode.UNAUTHORIZED);
	}

	@Test
	@DisplayName("AC-F9 익명 인증이면 UNAUTHORIZED 이다")
	void requireWithAnonymousIsUnauthorized() {
		SecurityContextHolder.getContext().setAuthentication(new AnonymousAuthenticationToken("key", "anonymousUser",
				AuthorityUtils.createAuthorityList("ROLE_ANONYMOUS")));

		assertBusiness(provider::require, ErrorCode.UNAUTHORIZED);
	}

	@Test
	@DisplayName("AC-F9 JWT 가 아닌 인증 객체도 UNAUTHORIZED 이다")
	void requireWithNonJwtAuthenticationIsUnauthorized() {
		SecurityContextHolder.getContext().setAuthentication(UsernamePasswordAuthenticationToken.authenticated(
				"someone", "n/a", AuthorityUtils.createAuthorityList("ROLE_USER")));

		assertBusiness(provider::require, ErrorCode.UNAUTHORIZED);
	}

	@Test
	@DisplayName("AC-F9 sub claim 이 없으면 UNAUTHORIZED 이다")
	void requireWithoutSubjectIsUnauthorized() {
		authenticateWith(jwtBuilder().claim("guest", true).build());

		assertBusiness(provider::require, ErrorCode.UNAUTHORIZED);
	}

	@Test
	@DisplayName("AC-F9 guest claim 이 없으면 UNAUTHORIZED 이다")
	void requireWithoutGuestClaimIsUnauthorized() {
		authenticateWith(jwtBuilder().subject("user-1").build());

		assertBusiness(provider::require, ErrorCode.UNAUTHORIZED);
	}

	@Test
	@DisplayName("AC-F9 assertOwner 는 소유자가 현재 사용자면 통과한다")
	void assertOwnerPassesForSameUser() {
		authenticateWith(jwtBuilder().subject("user-1").claim("guest", true).build());

		assertThatCode(() -> provider.assertOwner("user-1")).doesNotThrowAnyException();
	}

	@Test
	@DisplayName("AC-F9·F10 assertOwner 는 다른 사용자의 리소스이면 FORBIDDEN 이다")
	void assertOwnerRejectsOtherUser() {
		authenticateWith(jwtBuilder().subject("user-1").claim("guest", false).build());

		assertBusiness(() -> provider.assertOwner("user-2"), ErrorCode.FORBIDDEN);
	}

	@Test
	@DisplayName("AC-F9 assertOwner 는 소유자가 null 이어도 FORBIDDEN 이다")
	void assertOwnerRejectsNullOwner() {
		authenticateWith(jwtBuilder().subject("user-1").claim("guest", true).build());

		assertBusiness(() -> provider.assertOwner(null), ErrorCode.FORBIDDEN);
	}

	@Test
	@DisplayName("AC-F9 assertOwner 는 대소문자만 다른 userId 도 다른 사용자로 본다")
	void assertOwnerIsCaseSensitive() {
		authenticateWith(jwtBuilder().subject("User-1").claim("guest", true).build());

		assertBusiness(() -> provider.assertOwner("user-1"), ErrorCode.FORBIDDEN);
	}

	@Test
	@DisplayName("AC-F9 인증 없이 assertOwner 를 호출하면 UNAUTHORIZED 이다")
	void assertOwnerWithoutAuthenticationIsUnauthorized() {
		assertBusiness(() -> provider.assertOwner("user-1"), ErrorCode.UNAUTHORIZED);
	}
}
