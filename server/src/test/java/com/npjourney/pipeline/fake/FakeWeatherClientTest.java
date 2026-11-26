package com.npjourney.pipeline.fake;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("FakeWeatherClient")
class FakeWeatherClientTest {

	private final FakeWeatherClient client = new FakeWeatherClient();

	@ParameterizedTest(name = "AC-E24: ({0}, {1}) 에도 Optional.empty() 를 돌려준다")
	@CsvSource({
			"35.49, 126.89",
			"35.86, 127.74",
			"0.0, 0.0",
			"-90.0, 180.0",
			"90.0, -180.0"
	})
	void alwaysReturnsEmpty(double lat, double lng) {
		assertThat(client.forecast(lat, lng)).isEmpty();
	}
}
