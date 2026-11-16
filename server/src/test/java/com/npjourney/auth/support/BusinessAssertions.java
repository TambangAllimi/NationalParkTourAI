package com.npjourney.auth.support;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import org.assertj.core.api.ThrowableAssert.ThrowingCallable;

/** BusinessException 과 ErrorCode 를 한 줄로 확인한다. */
public final class BusinessAssertions {

	private BusinessAssertions() {
	}

	public static void assertBusiness(ThrowingCallable call, ErrorCode expected) {
		assertThatThrownBy(call).isInstanceOfSatisfying(BusinessException.class,
				e -> assertThat(e.errorCode()).isEqualTo(expected));
	}

	/** 던져진 BusinessException 을 돌려준다(메시지 비교용). */
	public static BusinessException thrownBy(ThrowingCallable call) {
		return (BusinessException) assertThatThrownBy(call).isInstanceOf(BusinessException.class).actual();
	}
}
