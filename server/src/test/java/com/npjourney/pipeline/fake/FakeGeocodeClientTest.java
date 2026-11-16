package com.npjourney.pipeline.fake;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

@DisplayName("FakeGeocodeClient")
class FakeGeocodeClientTest {

	private final FakeGeocodeClient client = new FakeGeocodeClient();

	@ParameterizedTest(name = "AC-E24: 주소 \"{0}\" 에도 Optional.empty() 를 돌려준다")
	@ValueSource(strings = {"전북 정읍시 내장산로 1", "Muju-gun, Jeonbuk", "존재하지 않는 주소 ###"})
	void alwaysReturnsEmpty(String address) {
		assertThat(client.geocode(address)).isEmpty();
	}

	@Test
	@DisplayName("AC-E24: 빈 주소 문자열도 Optional.empty() 를 돌려준다")
	void blankAddressReturnsEmpty() {
		assertThat(client.geocode("")).isEmpty();
	}
}
