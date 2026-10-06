package com.npjourney.auth.security;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.auth.support.ApiJson;
import com.npjourney.common.exception.ErrorCode;
import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.authentication.BadCredentialsException;
import org.springframework.security.authentication.InsufficientAuthenticationException;
import tools.jackson.databind.JsonNode;
import tools.jackson.databind.ObjectMapper;
import tools.jackson.databind.json.JsonMapper;

@DisplayName("401·403 핸들러: Spring 기본 본문이 아니라 ApiResultDto JSON 으로 응답한다")
class JsonSecurityHandlersTest {

	private static final ObjectMapper MAPPER = JsonMapper.builder().build();

	private final JsonAuthenticationEntryPoint entryPoint = new JsonAuthenticationEntryPoint(MAPPER);
	private final JsonAccessDeniedHandler accessDeniedHandler = new JsonAccessDeniedHandler(MAPPER);

	private static void assertJsonContentType(MockHttpServletResponse response) {
		assertThat(response.getContentType()).isNotNull();
		assertThat(MediaType.parseMediaType(response.getContentType()).isCompatibleWith(MediaType.APPLICATION_JSON))
				.isTrue();
	}

	@Test
	@DisplayName("AC-F1 401 은 UNAUTHORIZED JSON 본문과 WWW-Authenticate: Bearer 헤더를 쓴다")
	void entryPointWritesUnauthorizedJson() {
		MockHttpServletResponse response = new MockHttpServletResponse();

		entryPoint.commence(new MockHttpServletRequest("GET", "/api/v1/auth/me"), response,
				new InsufficientAuthenticationException("Full authentication is required"));

		assertThat(response.getStatus()).isEqualTo(401);
		assertJsonContentType(response);
		assertThat(response.getHeader("WWW-Authenticate")).startsWith("Bearer");
		JsonNode body = ApiJson.parse(ApiJson.bodyText(response));
		assertThat(ApiJson.keys(body)).isEqualTo(Set.of("data", "error", "success"));
		assertThat(body.get("success").booleanValue()).isFalse();
		assertThat(body.get("data").isNull()).isTrue();
		assertThat(body.get("error").get("code").stringValue()).isEqualTo("UNAUTHORIZED");
		assertThat(body.get("error").get("message").stringValue()).isEqualTo(ErrorCode.UNAUTHORIZED.defaultMessage());
	}

	@Test
	@DisplayName("AC-F13 401 본문은 예외의 내부 메시지를 노출하지 않고 고정 메시지만 쓴다")
	void entryPointDoesNotLeakExceptionMessage() {
		MockHttpServletResponse response = new MockHttpServletResponse();

		entryPoint.commence(new MockHttpServletRequest("GET", "/api/v1/auth/me"), response,
				new BadCredentialsException("Jwt expired at 2026-01-01T00:00:00Z internal-detail"));

		assertThat(ApiJson.bodyText(response)).doesNotContain("internal-detail").doesNotContain("expired");
	}

	@Test
	@DisplayName("AC-F7 403 은 FORBIDDEN JSON 본문을 쓴다")
	void accessDeniedHandlerWritesForbiddenJson() {
		MockHttpServletResponse response = new MockHttpServletResponse();

		accessDeniedHandler.handle(new MockHttpServletRequest("POST", "/api/v1/admin/places/import"), response,
				new AccessDeniedException("Access Denied internal-detail"));

		assertThat(response.getStatus()).isEqualTo(403);
		assertJsonContentType(response);
		JsonNode body = ApiJson.parse(ApiJson.bodyText(response));
		assertThat(ApiJson.keys(body)).isEqualTo(Set.of("data", "error", "success"));
		assertThat(body.get("success").booleanValue()).isFalse();
		assertThat(body.get("data").isNull()).isTrue();
		assertThat(body.get("error").get("code").stringValue()).isEqualTo("FORBIDDEN");
		assertThat(body.get("error").get("message").stringValue()).isEqualTo(ErrorCode.FORBIDDEN.defaultMessage());
		assertThat(ApiJson.bodyText(response)).doesNotContain("internal-detail");
	}

	@Test
	@DisplayName("401·403 본문은 계약(auth.error.json)의 코드·메시지와 같다")
	void bodiesMatchErrorContract() {
		MockHttpServletResponse unauthorized = new MockHttpServletResponse();
		MockHttpServletResponse forbidden = new MockHttpServletResponse();

		entryPoint.commence(new MockHttpServletRequest("GET", "/api/v1/auth/me"), unauthorized,
				new InsufficientAuthenticationException("x"));
		accessDeniedHandler.handle(new MockHttpServletRequest("GET", "/api/v1/admin/x"), forbidden,
				new AccessDeniedException("x"));

		JsonNode contract = ApiJson.contract("auth.error.json");
		assertThat(ApiJson.parse(ApiJson.bodyText(unauthorized)))
				.isEqualTo(contract.at("/responses/401/body"));
		assertThat(ApiJson.parse(ApiJson.bodyText(forbidden)))
				.isEqualTo(contract.at("/responses/403/body"));
	}
}
