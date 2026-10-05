package com.npjourney.common.security;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

@DisplayName("임시 사용자 식별(StubCurrentUserProvider)")
class StubCurrentUserProviderTest {

	private final StubCurrentUserProvider provider = new StubCurrentUserProvider();

	@AfterEach
	void clearRequest() {
		RequestContextHolder.resetRequestAttributes();
	}

	private void requestWithUserId(String userId) {
		MockHttpServletRequest request = new MockHttpServletRequest();
		if (userId != null) {
			request.addHeader("X-User-Id", userId);
		}
		RequestContextHolder.setRequestAttributes(new ServletRequestAttributes(request));
	}

	@Test
	@DisplayName("X-User-Id 헤더의 값을 사용자로 돌려준다")
	void readsHeader() {
		requestWithUserId("u-1");

		assertThat(provider.require().userId()).isEqualTo("u-1");
	}

	@Test
	@DisplayName("헤더가 없거나 비어 있으면 401(UNAUTHORIZED) 이다")
	void missingHeader() {
		requestWithUserId(null);
		assertThatThrownBy(provider::require).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));

		requestWithUserId(" ");
		assertThatThrownBy(provider::require).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
	}

	@Test
	@DisplayName("요청 컨텍스트가 없으면 401(UNAUTHORIZED) 이다")
	void noRequestContext() {
		assertThatThrownBy(provider::require).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.UNAUTHORIZED));
	}

	@Test
	@DisplayName("리소스 소유자가 다르면 403(FORBIDDEN) 이고 같으면 통과한다")
	void assertOwner() {
		requestWithUserId("u-1");

		provider.assertOwner("u-1");
		assertThatThrownBy(() -> provider.assertOwner("u-2")).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.FORBIDDEN));
	}

	@Test
	@DisplayName("운영(prod) 프로필에서는 등록되지 않아 인증 구현이 없으면 기동이 실패한다")
	void notRegisteredInProd() {
		new ApplicationContextRunner()
				.withUserConfiguration(StubCurrentUserProvider.class)
				.withInitializer(context -> context.getEnvironment().setActiveProfiles("prod"))
				.run(context -> assertThat(context).doesNotHaveBean(CurrentUserProvider.class));
	}

	@Test
	@DisplayName("prod 가 아닌 프로필에서는 등록된다")
	void registeredOutsideProd() {
		new ApplicationContextRunner()
				.withUserConfiguration(StubCurrentUserProvider.class)
				.run(context -> assertThat(context).hasSingleBean(CurrentUserProvider.class));
	}
}
