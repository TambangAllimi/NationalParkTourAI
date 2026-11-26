package com.npjourney.pipeline.fake;

import static com.npjourney.pipeline.contract.PortContractAssertions.assertWeightNonNegative;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.npjourney.common.enums.PlaceType;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

@DisplayName("FakeRatingWeightProvider")
class FakeRatingWeightProviderTest {

	private final FakeRatingWeightProvider provider = new FakeRatingWeightProvider();

	@ParameterizedTest(name = "AC-E6: ({0}, {1}) 의 가중치는 1.0 이다")
	@CsvSource({
			"PARK_COURSE, 900001",
			"LOCAL_POI, 900002",
			"PARK_COURSE, 1",
			"LOCAL_POI, 123456789",
			"PARK_COURSE, 9223372036854775807"
	})
	void alwaysReturnsNeutralWeight(PlaceType placeType, Long placeRefId) {
		assertThat(provider.weightOf(placeType, placeRefId)).isEqualTo(1.0);
	}

	@Test
	@DisplayName("AC-E6: 가중치는 계약(0 이상)을 지킨다")
	void weightSatisfiesContract() {
		assertWeightNonNegative(provider.weightOf(PlaceType.LOCAL_POI, 900002L));
	}

	@Test
	@DisplayName("AC-E7: placeType 이 null 이면 NullPointerException")
	void nullPlaceTypeIsRejected() {
		assertThatThrownBy(() -> provider.weightOf(null, 1L)).isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-E7: placeRefId 가 null 이면 NullPointerException")
	void nullPlaceRefIdIsRejected() {
		assertThatThrownBy(() -> provider.weightOf(PlaceType.LOCAL_POI, null)).isInstanceOf(NullPointerException.class);
	}
}
