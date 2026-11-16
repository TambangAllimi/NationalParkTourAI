package com.npjourney.auth.security;

import jakarta.servlet.http.HttpServletRequest;
import java.util.List;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.oauth2.server.resource.web.DefaultBearerTokenResolver;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;
import org.springframework.security.web.util.matcher.RequestMatcher;

/**
 * 토큰 무시 공개 경로({@link PublicEndpoints#TOKEN_IGNORED})면 null 을 돌려 토큰을 읽지 않고,
 * 그 밖에는 DefaultBearerTokenResolver 에 위임한다(AUTH-01 은 위임 쪽).
 */
public class PublicPathBearerTokenResolver implements BearerTokenResolver {

    private final List<RequestMatcher> tokenIgnoredMatchers = PublicEndpoints.TOKEN_IGNORED.stream()
            .map(endpoint -> (RequestMatcher) PathPatternRequestMatcher.withDefaults()
                    .matcher(endpoint.method(), endpoint.pattern()))
            .toList();

    private final BearerTokenResolver delegate = new DefaultBearerTokenResolver();

    @Override
    public String resolve(HttpServletRequest request) {
        if (tokenIgnoredMatchers.stream().anyMatch(matcher -> matcher.matches(request))) {
            return null;
        }
        return delegate.resolve(request);
    }
}
