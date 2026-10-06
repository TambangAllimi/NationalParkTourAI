package com.npjourney.auth.security;

import java.nio.charset.StandardCharsets;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * JWT 설정(app.jwt.*). 서명키가 약하거나 TTL 이 잘못되면 기동을 거부한다.
 * 오류 메시지에는 secret 값을 담지 않는다(요구 조건과 현재 바이트 수만).
 */
@ConfigurationProperties("app.jwt")
public record JwtProperties(String secret, long accessTokenTtlMinutes) {

    static final int MIN_SECRET_BYTES = 32;
    static final long MIN_TTL_MINUTES = 1;

    public JwtProperties {
        int secretBytes = secret == null ? 0 : secret.getBytes(StandardCharsets.UTF_8).length;
        if (secret == null || secret.isBlank() || secretBytes < MIN_SECRET_BYTES) {
            throw new IllegalArgumentException("app.jwt.secret 은 UTF-8 기준 " + MIN_SECRET_BYTES
                    + "바이트 이상이어야 합니다(현재 " + secretBytes + "바이트). JWT_SECRET 환경변수를 확인하세요.");
        }
        if (accessTokenTtlMinutes < MIN_TTL_MINUTES) {
            throw new IllegalArgumentException("app.jwt.access-token-ttl-minutes 는 " + MIN_TTL_MINUTES
                    + " 이상이어야 합니다(현재 " + accessTokenTtlMinutes + ").");
        }
    }
}
