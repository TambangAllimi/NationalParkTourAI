package com.npjourney.pipeline.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.within;

import com.npjourney.common.dto.GeoPointDto;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/** 반경 상자(AC-G6). Spring 없음. */
@DisplayName("BoundingBox 반경 상자")
class BoundingBoxTest {

	private static final double TOLERANCE = 1e-9;

	@Test
	@DisplayName("AC-G6 around(35.0, 127.0) 은 (34.955, 35.045, 126.955, 127.045) 다")
	void aroundCenter() {
		BoundingBox box = BoundingBox.around(new GeoPointDto(35.0, 127.0));

		assertThat(box.minLat()).isCloseTo(34.955, within(TOLERANCE));
		assertThat(box.maxLat()).isCloseTo(35.045, within(TOLERANCE));
		assertThat(box.minLng()).isCloseTo(126.955, within(TOLERANCE));
		assertThat(box.maxLng()).isCloseTo(127.045, within(TOLERANCE));
	}
}
