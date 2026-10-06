package com.npjourney.common.exception;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

@WebMvcTest(GlobalExceptionHandlerTest.ThrowingController.class)
// 테스트 클래스의 중첩 클래스는 컴포넌트 스캔에서 제외되므로 컨트롤러를 명시적으로 import 한다.
@Import({GlobalExceptionHandler.class, GlobalExceptionHandlerTest.PermitAllSecurityConfig.class,
		GlobalExceptionHandlerTest.ThrowingController.class})
@DisplayName("전역 예외 처리: 모든 오류가 ApiResultDto 형식이며 상태 코드를 보존한다")
class GlobalExceptionHandlerTest {

	@Autowired
	MockMvc mockMvc;

	/**
	 * 이 테스트의 목적은 오류 본문 형식이므로 인증은 끄고 모든 요청을 허용한다.
	 * 인증 응답(401·403) 형식은 auth 슬라이스의 테스트가 실제 SecurityConfig 로 검증한다.
	 */
	@TestConfiguration
	static class PermitAllSecurityConfig {

		@Bean
		SecurityFilterChain permitAllFilterChain(HttpSecurity http) throws Exception {
			return http.csrf(csrf -> csrf.disable())
					.authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
					.build();
		}
	}

	@RestController
	static class ThrowingController {

		record Body(@NotBlank String name) {
		}

		@GetMapping("/test/business")
		void business() {
			throw new BusinessException(ErrorCode.JOURNEY_NOT_FOUND);
		}

		@GetMapping("/test/boom")
		void boom() {
			throw new IllegalStateException("내부 구현 세부 정보");
		}

		@GetMapping("/test/illegal-argument")
		void illegalArgument() {
			throw new IllegalArgumentException("서버 코드의 버그");
		}

		@PostMapping("/test/validate")
		void validate(@Valid @RequestBody Body body) {
		}

		@GetMapping("/test/typed")
		void typed(@RequestParam int n) {
		}
	}

	@Test
	@DisplayName("업무 예외는 ErrorCode 의 상태와 코드로 응답한다")
	void businessException() throws Exception {
		mockMvc.perform(get("/test/business"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.data").doesNotExist())
				.andExpect(jsonPath("$.error.code").value("JOURNEY_NOT_FOUND"));
	}

	@Test
	@DisplayName("요청 본문 검증 실패는 400 이며 실패한 필드 이름을 알려준다")
	void bodyValidation() throws Exception {
		mockMvc.perform(post("/test/validate").contentType(MediaType.APPLICATION_JSON).content("{\"name\":\"\"}"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"))
				.andExpect(jsonPath("$.error.message").value(org.hamcrest.Matchers.containsString("name")));
	}

	@Test
	@DisplayName("깨진 JSON 본문은 400 이다")
	void malformedJson() throws Exception {
		mockMvc.perform(post("/test/validate").contentType(MediaType.APPLICATION_JSON).content("{"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
	}

	@Test
	@DisplayName("파라미터 타입이 맞지 않으면 400 이다")
	void typeMismatch() throws Exception {
		mockMvc.perform(get("/test/typed").param("n", "abc"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
	}

	@Test
	@DisplayName("필수 파라미터가 없으면 400 이다")
	void missingParameter() throws Exception {
		mockMvc.perform(get("/test/typed"))
				.andExpect(status().isBadRequest())
				.andExpect(jsonPath("$.error.code").value("INVALID_REQUEST"));
	}

	@Test
	@DisplayName("존재하지 않는 경로는 500 이 아니라 404 이다")
	void unknownPath() throws Exception {
		mockMvc.perform(get("/test/does-not-exist"))
				.andExpect(status().isNotFound())
				.andExpect(jsonPath("$.success").value(false))
				.andExpect(jsonPath("$.error.code").value("RESOURCE_NOT_FOUND"));
	}

	@Test
	@DisplayName("허용되지 않은 HTTP 메서드는 500 이 아니라 405 이다")
	void methodNotAllowed() throws Exception {
		mockMvc.perform(post("/test/business"))
				.andExpect(status().isMethodNotAllowed())
				.andExpect(jsonPath("$.error.code").value("METHOD_NOT_ALLOWED"));
	}

	@Test
	@DisplayName("지원하지 않는 Content-Type 은 415 이다")
	void unsupportedMediaType() throws Exception {
		mockMvc.perform(post("/test/validate").contentType(MediaType.TEXT_PLAIN).content("x"))
				.andExpect(status().isUnsupportedMediaType())
				.andExpect(jsonPath("$.error.code").value("UNSUPPORTED_MEDIA_TYPE"));
	}

	@Test
	@DisplayName("예상하지 못한 예외는 500 이고 내부 메시지를 노출하지 않는다")
	void unexpectedException() throws Exception {
		mockMvc.perform(get("/test/boom"))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"))
				.andExpect(jsonPath("$.error.message").value(
						org.hamcrest.Matchers.not(org.hamcrest.Matchers.containsString("내부 구현"))));
	}

	@Test
	@DisplayName("서버 코드의 IllegalArgumentException 은 클라이언트 잘못(400)으로 숨기지 않고 500 이다")
	void illegalArgumentIsServerError() throws Exception {
		mockMvc.perform(get("/test/illegal-argument"))
				.andExpect(status().isInternalServerError())
				.andExpect(jsonPath("$.error.code").value("INTERNAL_ERROR"));
	}
}
