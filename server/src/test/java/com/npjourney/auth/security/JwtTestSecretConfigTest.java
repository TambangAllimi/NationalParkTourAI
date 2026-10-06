package com.npjourney.auth.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.JwtTestSupport;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.ConfigDataApplicationContextInitializer;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;

/**
 * Handoff 7.1 가정 ④: classpath:/config/application.yml 이 메인 application.yml 에 병합된다.
 * 병합되지 않으면 JWT secret 검증(AC-G1) 때문에 모든 @SpringBootTest 가 기동하지 못한다.
 */
@DisplayName("테스트 설정 병합(AC-G6, 가정 4)")
class JwtTestSecretConfigTest {

	private final ApplicationContextRunner runner = new ApplicationContextRunner()
			.withInitializer(new ConfigDataApplicationContextInitializer());

	@Test
	@DisplayName("AC-G6 config/application.yml 의 테스트 secret 이 메인 설정과 병합되어 32바이트 이상으로 주입된다")
	void testSecretIsMergedWithMainConfig() {
		runner.run(context -> {
			String secret = context.getEnvironment().getProperty("app.jwt.secret");

			assertThat(secret).isEqualTo(JwtTestSupport.SECRET);
			assertThat(secret.getBytes(StandardCharsets.UTF_8)).hasSizeGreaterThanOrEqualTo(32);
		});
	}

	@Test
	@DisplayName("AC-G6 메인 application.yml 의 다른 값은 가려지지 않고 그대로 보인다")
	void mainConfigIsNotShadowed() {
		runner.run(context -> {
			assertThat(context.getEnvironment().getProperty("app.jwt.access-token-ttl-minutes", Long.class))
					.isEqualTo(JwtTestSupport.TTL_MINUTES);
			assertThat(context.getEnvironment().getProperty("spring.application.name"))
					.isEqualTo("national-park-tour-ai");
		});
	}
}
