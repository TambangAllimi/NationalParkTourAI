package com.npjourney.auth.security;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;

/**
 * 토큰 무시 공개 경로({@link PublicEndpoints#TOKEN_IGNORED})면 null 을 돌려 토큰을 읽지 않고,
 * 그 밖에는 DefaultBearerTokenResolver 에 위임한다(AUTH-01 은 위임 쪽).
 */
public class PublicPathBearerTokenResolver implements BearerTokenResolver {

    @Override
    public String resolve(HttpServletRequest request) {
        throw new UnsupportedOperationException("not implemented");
    }
}
