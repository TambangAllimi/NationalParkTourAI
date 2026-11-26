package com.npjourney.pipeline.support;

import static org.assertj.core.api.Assertions.assertThatThrownBy;

import java.util.List;

/** DTO 접근자가 돌려주는 목록이 수정 불가인지 확인하는 공용 검증(AC-A2). */
public final class ImmutabilityAssertions {

	private ImmutabilityAssertions() {
	}

	/** add / remove / clear 가 모두 UnsupportedOperationException 이어야 한다. */
	@SuppressWarnings("unchecked")
	public static void assertUnmodifiable(List<?> list) {
		List<Object> raw = (List<Object>) list;
		assertThatThrownBy(() -> raw.add(null)).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(() -> raw.remove(0)).isInstanceOf(UnsupportedOperationException.class);
		assertThatThrownBy(raw::clear).isInstanceOf(UnsupportedOperationException.class);
	}
}
