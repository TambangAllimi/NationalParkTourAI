package com.npjourney.pipeline.search;

import static org.assertj.core.api.Assertions.assertThat;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.ParkName;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;

/** 권역 대표 좌표(AC-A14 단위). orchestration RegionAnchors 와 같은 값이어야 한다. */
@DisplayName("SearchAnchors 권역 대표 좌표")
class SearchAnchorsTest {

	@Test
	@DisplayName("AC-A14 내장산 대표 좌표는 (35.4880, 126.8860) 이다")
	void naejangsan() {
		assertThat(SearchAnchors.pointOf(ParkName.NAEJANGSAN)).isEqualTo(new GeoPointDto(35.4880, 126.8860));
	}

	@Test
	@DisplayName("AC-A14 덕유산 대표 좌표는 (35.8640, 127.7420) 이다")
	void deogyusan() {
		assertThat(SearchAnchors.pointOf(ParkName.DEOGYUSAN)).isEqualTo(new GeoPointDto(35.8640, 127.7420));
	}

	@ParameterizedTest(name = "AC-A14 {0} 좌표가 있다")
	@EnumSource(ParkName.class)
	@DisplayName("AC-A14 모든 ParkName 에 대표 좌표가 있다")
	void coversEveryPark(ParkName park) {
		assertThat(SearchAnchors.pointOf(park)).isNotNull();
	}
}
