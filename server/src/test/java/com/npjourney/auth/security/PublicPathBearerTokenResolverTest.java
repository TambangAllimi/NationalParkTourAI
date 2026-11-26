package com.npjourney.auth.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.security.PublicEndpoints.Endpoint;
import java.util.List;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.Arguments;
import org.junit.jupiter.params.provider.MethodSource;
import org.springframework.http.HttpMethod;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockServletContext;
import org.springframework.test.web.servlet.request.MockMvcRequestBuilders;

@DisplayName("PublicPathBearerTokenResolver: 공개 경로는 토큰을 읽지 않는다")
class PublicPathBearerTokenResolverTest {

	private static final String TOKEN = "header.payload.signature";

	private final PublicPathBearerTokenResolver resolver = new PublicPathBearerTokenResolver();

	/** MockMvc 와 같은 방식으로 pathInfo·servletPath 를 채운 요청을 만든다. */
	private static MockHttpServletRequest request(HttpMethod method, String path, String authorization) {
		var builder = MockMvcRequestBuilders.request(method, path);
		if (authorization != null) {
			builder.header("Authorization", authorization);
		}
		return builder.buildRequest(new MockServletContext());
	}

	/** 패턴의 와일드카드를 구체적인 경로로 바꾼다. */
	private static String concretePath(String pattern) {
		return pattern.replace("/**", "/x/y").replace("*", "1");
	}

	static Stream<Arguments> tokenIgnoredEndpoints() {
		return PublicEndpoints.TOKEN_IGNORED.stream()
				.map(endpoint -> Arguments.of(endpoint.method(), concretePath(endpoint.pattern())));
	}

	static Stream<Arguments> tokenOptionalEndpoints() {
		return PublicEndpoints.TOKEN_OPTIONAL.stream()
				.map(endpoint -> Arguments.of(endpoint.method(), concretePath(endpoint.pattern())));
	}

	static Stream<Arguments> protectedRequests() {
		return Stream.of(
				Arguments.of(HttpMethod.GET, "/api/v1/auth/me"),
				Arguments.of(HttpMethod.GET, "/api/v1/places/local"),
				Arguments.of(HttpMethod.GET, "/api/v1/users/guest"),
				Arguments.of(HttpMethod.POST, "/api/v1/themes"),
				Arguments.of(HttpMethod.GET, "/api/v1/themes/1/extra"),
				Arguments.of(HttpMethod.GET, "/actuator/info"),
				Arguments.of(HttpMethod.POST, "/api/v1/admin/places/import"),
				Arguments.of(HttpMethod.GET, "/api/v1/journeys/abc"));
	}

	@ParameterizedTest(name = "[{index}] {0} {1}")
	@MethodSource("tokenIgnoredEndpoints")
	@DisplayName("AC-A4·D8·F11 토큰 무시 공개 경로는 Authorization 헤더가 있어도 null 을 돌려준다")
	void ignoresTokenOnPublicPaths(HttpMethod method, String path) {
		assertThat(resolver.resolve(request(method, path, "Bearer " + TOKEN))).isNull();
	}

	@ParameterizedTest(name = "[{index}] {0} {1}")
	@MethodSource("tokenOptionalEndpoints")
	@DisplayName("AC-C7 선택적 토큰 경로(signup)는 토큰을 읽어서 돌려준다")
	void readsTokenOnOptionalPaths(HttpMethod method, String path) {
		assertThat(resolver.resolve(request(method, path, "Bearer " + TOKEN))).isEqualTo(TOKEN);
	}

	@ParameterizedTest(name = "[{index}] {0} {1}")
	@MethodSource("protectedRequests")
	@DisplayName("AC-F1 보호 경로(메서드가 다른 공개 경로 포함)는 토큰을 읽어서 돌려준다")
	void readsTokenOnProtectedPaths(HttpMethod method, String path) {
		assertThat(resolver.resolve(request(method, path, "Bearer " + TOKEN))).isEqualTo(TOKEN);
	}

	@ParameterizedTest(name = "[{index}] {0} {1}")
	@MethodSource("protectedRequests")
	@DisplayName("Authorization 헤더가 없으면 보호 경로도 null 이다")
	void returnsNullWithoutHeader(HttpMethod method, String path) {
		assertThat(resolver.resolve(request(method, path, null))).isNull();
	}

	@Test
	@DisplayName("AC-F4 Bearer 가 아닌 Authorization(Basic)은 읽지 않는다")
	void ignoresBasicAuthorization() {
		assertThat(resolver.resolve(request(HttpMethod.GET, "/api/v1/auth/me", "Basic dXNlcjpwYXNz"))).isNull();
	}

	@Test
	@DisplayName("공개 경로 목록은 permitAll 과 토큰 무시 목록의 단일 출처이며 선택적 토큰 경로는 signup 하나뿐이다")
	void publicEndpointConstantsAreConsistent() {
		List<Endpoint> optional = PublicEndpoints.TOKEN_OPTIONAL;

		assertThat(optional).containsExactly(new Endpoint(HttpMethod.POST, "/api/v1/auth/signup"));
		assertThat(PublicEndpoints.PERMIT_ALL)
				.containsExactlyInAnyOrderElementsOf(Stream.concat(PublicEndpoints.TOKEN_IGNORED.stream(), optional.stream()).toList());
		assertThat(PublicEndpoints.TOKEN_IGNORED).doesNotContainAnyElementsOf(optional);
	}
}
