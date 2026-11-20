package com.npjourney.pipeline.search;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.BDDMockito.given;

import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.embeddable.SourceInfo;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.enums.PoiCategory;
import com.npjourney.common.enums.RegionName;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.place.entity.LocalPoi;
import java.util.Optional;
import java.util.stream.Stream;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.extension.ExtendWith;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.MethodSource;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

/**
 * local_poi.lat·lng 는 스키마상 NOT NULL 이라 좌표 없는 POI 를 DB 에 넣을 수 없다. 그래서 AC-PT-R4 의 POI 분기는
 * 저장소를 모킹해 확인한다(코스 분기는 DbPlaceResolverIntegrationTest).
 */
@ExtendWith(MockitoExtension.class)
@DisplayName("DbPlaceResolver 단위 (좌표 없는 POI)")
class DbPlaceResolverTest {

	private static final long POI_ID = 7L;

	@Mock
	CourseCandidateRepository courseRepository;

	@Mock
	PoiCandidateRepository poiRepository;

	static Stream<GeoPoint> missingPoints() {
		return Stream.of(null, new GeoPoint(null, null), new GeoPoint(35.5, null));
	}

	@ParameterizedTest(name = "point={0}")
	@MethodSource("missingPoints")
	@DisplayName("AC-PT-R4 좌표가 없는 POI → PLACE_NOT_FOUND")
	void poiWithoutCoordinatesIsNotFound(GeoPoint point) {
		LocalPoi poi = LocalPoi.create(RegionName.MUJU, PoiCategory.FOOD, "좌표없는식당", point,
				new SourceInfo(DataSource.PLAN_B_PUBLIC, null));
		given(poiRepository.findById(POI_ID)).willReturn(Optional.of(poi));
		DbPlaceResolver resolver = new DbPlaceResolver(courseRepository, poiRepository);

		assertThatThrownBy(() -> resolver.resolve(PlaceType.LOCAL_POI, POI_ID))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.PLACE_NOT_FOUND));
	}
}
