package com.npjourney.auth.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.auth.support.JwtTestSupport;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtException;

@DisplayName("JwtTokenProvider: accessToken 발급")
class JwtTokenProviderTest {

	private static final Instant FIXED_NOW = Instant.parse("2026-01-01T00:00:00Z");

	private static JwtTokenProvider providerAt(Instant now, long ttlMinutes) {
		return new JwtTokenProvider(JwtTestSupport.encoder(JwtTestSupport.SECRET),
				new JwtProperties(JwtTestSupport.SECRET, ttlMinutes), Clock.fixed(now, ZoneOffset.UTC));
	}

	private static Jwt read(String token) {
		return JwtTestSupport.claimsReader(JwtTestSupport.SECRET).decode(token);
	}

	@Test
	@DisplayName("AC-A2 게스트 토큰은 alg=HS256, sub=userId, guest=true, iat=Clock 시각, exp=iat+TTL 이다")
	void guestTokenClaims() {
		String token = providerAt(FIXED_NOW, 120).issue("user-1", true);

		Jwt jwt = read(token);
		assertThat(jwt.getHeaders().get("alg")).isEqualTo(MacAlgorithm.HS256.getName());
		assertThat(jwt.getSubject()).isEqualTo("user-1");
		assertThat((Boolean) jwt.getClaim("guest")).isTrue();
		assertThat(jwt.getIssuedAt()).isEqualTo(FIXED_NOW);
		assertThat(jwt.getExpiresAt()).isEqualTo(FIXED_NOW.plus(Duration.ofMinutes(120)));
	}

	@Test
	@DisplayName("AC-B1 회원 토큰은 guest=false 이다")
	void memberTokenHasGuestFalse() {
		Jwt jwt = read(providerAt(FIXED_NOW, 120).issue("user-2", false));

		assertThat(jwt.getSubject()).isEqualTo("user-2");
		assertThat((Boolean) jwt.getClaim("guest")).isFalse();
	}

	@Test
	@DisplayName("claim 은 sub, guest, iat, exp 네 개뿐이다(iss·aud·jti 없음)")
	void onlyDocumentedClaims() {
		Jwt jwt = read(providerAt(FIXED_NOW, 120).issue("user-1", true));

		assertThat(jwt.getClaims().keySet()).containsExactlyInAnyOrder("sub", "guest", "iat", "exp");
	}

	@Test
	@DisplayName("AC-A2 만료 시각은 설정한 TTL(분)을 따른다(경계값 1분)")
	void expirationFollowsConfiguredTtl() {
		Jwt jwt = read(providerAt(FIXED_NOW, 1).issue("user-1", true));

		assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofMinutes(1));
	}

	@Test
	@DisplayName("같은 입력과 같은 Clock 이면 같은 claim 이 나온다(결정론)")
	void sameInputSameClaims() {
		JwtTokenProvider provider = providerAt(FIXED_NOW, 120);

		Jwt first = read(provider.issue("user-1", true));
		Jwt second = read(provider.issue("user-1", true));

		assertThat(first.getClaims()).isEqualTo(second.getClaims());
	}

	@Test
	@DisplayName("발급한 토큰은 같은 secret 의 HS256 디코더로 검증되고 다른 secret 으로는 거부된다")
	void validatedOnlyBySameSecret() {
		String token = providerAt(Instant.now(), 120).issue("user-1", true);

		assertThat(JwtTestSupport.decoder(JwtTestSupport.SECRET).decode(token).getSubject()).isEqualTo("user-1");
		assertThatThrownBy(() -> JwtTestSupport.decoder(JwtTestSupport.OTHER_SECRET).decode(token))
				.isInstanceOf(JwtException.class);
	}

	@Test
	@DisplayName("AC-G5 과거 시각 Clock 으로 발급한 토큰은 실제 시각의 디코더에서 만료로 거부된다")
	void pastClockTokenIsExpired() {
		Instant longAgo = Instant.now().minus(Duration.ofDays(1));
		String token = providerAt(longAgo, 120).issue("user-1", true);

		assertThatThrownBy(() -> JwtTestSupport.decoder(JwtTestSupport.SECRET).decode(token))
				.isInstanceOf(JwtException.class);
	}
}
