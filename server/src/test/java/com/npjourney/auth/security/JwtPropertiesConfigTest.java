package com.npjourney.auth.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.auth.support.JwtTestSupport;
import com.npjourney.common.security.CurrentUserProvider;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.boot.test.context.assertj.AssertableApplicationContext;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtException;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

@DisplayName("JwtProperties·JwtConfig: 서명키 검증과 기동(AC-G1~G5)")
class JwtPropertiesConfigTest {

	private static final String VALID_TTL = "app.jwt.access-token-ttl-minutes=120";

	/** JwtConfig 가 요구하는 외부 빈은 Jackson 3 ObjectMapper(401·403 핸들러용)뿐이다. */
	private final ApplicationContextRunner runner = new ApplicationContextRunner()
			.withUserConfiguration(JwtConfig.class, JwtTokenProvider.class, JwtCurrentUserProvider.class)
			.withBean(ObjectMapper.class, () -> JsonMapper.builder().build());

	private static String causeMessages(Throwable failure) {
		StringBuilder messages = new StringBuilder();
		for (Throwable cause = failure; cause != null; cause = cause.getCause()) {
			messages.append(cause.getMessage()).append('\n');
		}
		return messages.toString();
	}

	private static void assertStartupFailsWithoutLeakingSecret(AssertableApplicationContext context, String secret) {
		assertThat(context).hasFailed();
		String messages = causeMessages(context.getStartupFailure());
		assertThat(messages).contains("app.jwt.secret").contains("32");
		if (!secret.isBlank()) {
			assertThat(messages).doesNotContain(secret);
		}
	}

	@ParameterizedTest(name = "[{index}] secret=\"{0}\"")
	@ValueSource(strings = {"", "   "})
	@DisplayName("AC-G1 secret 이 빈 문자열·공백이면 기동에 실패하고 원인에 app.jwt.secret 과 32바이트 요건이 있다")
	void blankSecretFailsStartup(String secret) {
		runner.withPropertyValues("app.jwt.secret=" + secret, VALID_TTL)
				.run(context -> assertStartupFailsWithoutLeakingSecret(context, secret));
	}

	@Test
	@DisplayName("AC-G1 secret 설정이 아예 없어도 기동에 실패한다")
	void missingSecretFailsStartup() {
		runner.withPropertyValues(VALID_TTL)
				.run(context -> assertStartupFailsWithoutLeakingSecret(context, ""));
	}

	@Test
	@DisplayName("AC-G2 ASCII 31바이트는 실패하고 오류 메시지에 secret 값이 없다")
	void asciiThirtyOneBytesFails() {
		String secret = "k".repeat(31);

		runner.withPropertyValues("app.jwt.secret=" + secret, VALID_TTL)
				.run(context -> assertStartupFailsWithoutLeakingSecret(context, secret));
	}

	@Test
	@DisplayName("AC-G2 한글 10자 + 'a' 는 문자 수가 아니라 UTF-8 바이트(31)로 판단해 실패한다")
	void multiByteThirtyOneBytesFails() {
		String secret = "가".repeat(10) + "a";

		runner.withPropertyValues("app.jwt.secret=" + secret, VALID_TTL)
				.run(context -> assertStartupFailsWithoutLeakingSecret(context, secret));
	}

	@ParameterizedTest(name = "[{index}] 32바이트 secret 으로 기동한다")
	@ValueSource(strings = {"abcdefghijklmnopqrstuvwxyz012345", "가가가가가가가가가가ab"})
	@DisplayName("AC-G2 정확히 32바이트(ASCII, 한글 혼합)면 기동에 성공하고 인코더·디코더가 등록된다")
	void thirtyTwoBytesSucceeds(String secret) {
		runner.withPropertyValues("app.jwt.secret=" + secret, VALID_TTL).run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context).hasSingleBean(JwtEncoder.class).hasSingleBean(JwtDecoder.class);
		});
	}

	@ParameterizedTest(name = "[{index}] ttl={0}")
	@ValueSource(strings = {"0", "-1", "-120"})
	@DisplayName("AC-G3 access-token-ttl-minutes 가 0 이하이면 기동에 실패한다")
	void nonPositiveTtlFailsStartup(String ttl) {
		runner.withPropertyValues("app.jwt.secret=" + JwtTestSupport.SECRET, "app.jwt.access-token-ttl-minutes=" + ttl)
				.run(context -> assertThat(context).hasFailed());
	}

	@Test
	@DisplayName("AC-G3 ttl 1분은 경계값으로 허용된다")
	void oneMinuteTtlIsAllowed() {
		runner.withPropertyValues("app.jwt.secret=" + JwtTestSupport.SECRET, "app.jwt.access-token-ttl-minutes=1")
				.run(context -> {
					assertThat(context).hasNotFailed();
					assertThat(context).hasSingleBean(JwtDecoder.class);
				});
	}

	@Test
	@DisplayName("AC-G4 유효한 설정이면 JwtEncoder·JwtDecoder·JwtTokenProvider·CurrentUserProvider(JwtCurrentUserProvider)가 등록된다")
	void validConfigurationRegistersBeans() {
		runner.withPropertyValues("app.jwt.secret=" + JwtTestSupport.SECRET, VALID_TTL).run(context -> {
			assertThat(context).hasNotFailed();
			assertThat(context).hasSingleBean(JwtEncoder.class);
			assertThat(context).hasSingleBean(JwtDecoder.class);
			assertThat(context).hasSingleBean(JwtTokenProvider.class);
			assertThat(context).hasSingleBean(CurrentUserProvider.class);
			assertThat(context.getBean(CurrentUserProvider.class)).isInstanceOf(JwtCurrentUserProvider.class);
		});
	}

	@Test
	@DisplayName("AC-G4 JwtTokenProvider 로 발급한 토큰은 컨텍스트의 JwtDecoder 로 검증되고 다른 secret 의 디코더로는 거부된다")
	void issuedTokenIsVerifiedBySameConfiguration() {
		runner.withPropertyValues("app.jwt.secret=" + JwtTestSupport.SECRET, VALID_TTL).run(context -> {
			String token = context.getBean(JwtTokenProvider.class).issue("user-1", true);

			Jwt jwt = context.getBean(JwtDecoder.class).decode(token);
			assertThat(jwt.getSubject()).isEqualTo("user-1");
			assertThat((Boolean) jwt.getClaim("guest")).isTrue();
			assertThat(Duration.between(jwt.getIssuedAt(), jwt.getExpiresAt())).isEqualTo(Duration.ofMinutes(120));
			assertThatThrownBy(() -> JwtTestSupport.decoder(JwtTestSupport.OTHER_SECRET).decode(token))
					.isInstanceOf(JwtException.class);
		});
	}

	@Test
	@DisplayName("AC-G4 컨텍스트의 JwtDecoder 는 테스트가 직접 만든 정상 토큰을 받아들인다")
	void decoderAcceptsIndependentlyBuiltValidToken() {
		runner.withPropertyValues("app.jwt.secret=" + JwtTestSupport.SECRET, VALID_TTL).run(context -> {
			Jwt jwt = context.getBean(JwtDecoder.class).decode(JwtTestSupport.validToken("user-9", false));

			assertThat(jwt.getSubject()).isEqualTo("user-9");
		});
	}

	@ParameterizedTest(name = "[{index}] {0}")
	@MethodSource("com.npjourney.auth.support.JwtTestSupport#expiredAndInvalidTokens")
	@DisplayName("AC-F2·F3 컨텍스트의 JwtDecoder 는 만료(시계 오차 0초, 가정 2)·위조 토큰을 거부한다")
	void decoderRejectsExpiredAndForgedTokens(String description, String token) {
		runner.withPropertyValues("app.jwt.secret=" + JwtTestSupport.SECRET, VALID_TTL).run(context ->
				assertThatThrownBy(() -> context.getBean(JwtDecoder.class).decode(token))
						.as(description).isInstanceOf(JwtException.class));
	}

	@Test
	@DisplayName("AC-G5 과거 시각 Clock 으로 발급한 토큰은 컨텍스트의 JwtDecoder 에서 만료로 거부된다")
	void pastClockTokenIsRejected() {
		runner.withPropertyValues("app.jwt.secret=" + JwtTestSupport.SECRET, VALID_TTL).run(context -> {
			Clock past = Clock.fixed(Instant.now().minus(Duration.ofDays(1)), ZoneOffset.UTC);
			JwtTokenProvider provider = new JwtTokenProvider(context.getBean(JwtEncoder.class),
					new JwtProperties(JwtTestSupport.SECRET, 120), past);

			String token = provider.issue("user-1", true);

			assertThatThrownBy(() -> context.getBean(JwtDecoder.class).decode(token)).isInstanceOf(JwtException.class);
		});
	}
}
