package com.npjourney.auth.security;

import java.util.List;
import java.util.stream.Stream;
import org.springframework.http.HttpMethod;

/**
 * 공개 경로의 단일 출처. permitAll 과 "토큰 무시 목록"이 같은 상수를 써야 어긋나지 않는다.
 * 매칭은 HTTP 메서드까지 포함한다.
 */
public final class PublicEndpoints {

    public record Endpoint(HttpMethod method, String pattern) {
    }

    /** 공개 경로. Authorization 헤더가 있어도 읽지 않는다(만료·위조 토큰이 붙어도 정상 처리). */
    public static final List<Endpoint> TOKEN_IGNORED = List.of(
            new Endpoint(HttpMethod.POST, "/api/v1/users/guest"),
            new Endpoint(HttpMethod.POST, "/api/v1/auth/login"),
            new Endpoint(HttpMethod.GET, "/api/v1/themes"),
            new Endpoint(HttpMethod.GET, "/api/v1/themes/*"),
            new Endpoint(HttpMethod.GET, "/api/v1/places/*/*"),
            new Endpoint(HttpMethod.GET, "/actuator/health"),
            new Endpoint(HttpMethod.GET, "/actuator/health/**"),
            new Endpoint(HttpMethod.GET, "/uploads/photos/**"));

    /** 공개이지만 토큰이 있으면 검증하는 경로(검증 실패는 401). AUTH-01 하나뿐이다. */
    public static final List<Endpoint> TOKEN_OPTIONAL = List.of(
            new Endpoint(HttpMethod.POST, "/api/v1/auth/signup"));

    /** permitAll 대상 전체. */
    public static final List<Endpoint> PERMIT_ALL =
            Stream.concat(TOKEN_IGNORED.stream(), TOKEN_OPTIONAL.stream()).toList();

    private PublicEndpoints() {
    }
}
