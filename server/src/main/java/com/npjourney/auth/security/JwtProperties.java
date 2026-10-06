package com.npjourney.auth.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * JWT 설정(app.jwt.*). A-1 에서는 값만 바인딩한다.
 * secret(32바이트 이상)·TTL(1분 이상) 검증과 기동 거부는 A-2 에서 구현한다.
 */
@ConfigurationProperties("app.jwt")
public record JwtProperties(String secret, long accessTokenTtlMinutes) {
}
