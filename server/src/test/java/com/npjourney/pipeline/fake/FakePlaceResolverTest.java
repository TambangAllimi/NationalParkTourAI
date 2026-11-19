package com.npjourney.pipeline.fake;

import static com.npjourney.pipeline.support.SessionConditionFixtures.withRegion;
import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.place.repository.LocalPoiRepository;
import java.util.Optional;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.EnumSource;

@DisplayName("FakePlaceResolver")
class FakePlaceResolverTest {

	/** DB 에 LOCAL_POI 가 하나도 없는 상태: 샘플에 없는 LOCAL_POI 는 PLACE_NOT_FOUND 여야 한다. */
	private final LocalPoiRepository localPoiRepository = emptyLocalPoiRepository();

	private final FakePlaceResolver resolver = new FakePlaceResolver(localPoiRepository);

	private static LocalPoiRepository emptyLocalPoiRepository() {
		LocalPoiRepository repository = mock(LocalPoiRepository.class);
		when(repository.findById(any())).thenReturn(Optional.empty());
		return repository;
	}

	// Handoff 2.5 의 샘플 장소 표 (기대값을 구현 상수 import 없이 직접 적는다)
	@ParameterizedTest(name = "AC-E21: {0}/{1} {2} 를 조회하면 (type, id, name, category, point) 가 일치한다")
	@CsvSource({
			"PARK_COURSE, 900001, 내장산 단풍길 탐방로(샘플), TRAIL, 35.4890, 126.8890",
			"LOCAL_POI, 900002, 정읍 한식당(샘플), FOOD, 35.5000, 126.8800",
			"LOCAL_POI, 900003, 내장호 전망대(샘플), SIGHTSEEING, 35.4850, 126.8950",
			"PARK_COURSE, 900101, 덕유산 향적봉 탐방로(샘플), TRAIL, 35.8604, 127.7466",
			"LOCAL_POI, 900102, 무주 향토식당(샘플), FOOD, 35.8700, 127.7300",
			"LOCAL_POI, 900103, 덕유산 전망 쉼터(샘플), SIGHTSEEING, 35.8650, 127.7400"
	})
	void resolvesSampleCandidate(
			PlaceType placeType, long placeRefId, String name, PlaceCategory category, double lat, double lng) {
		PlaceCandidateDto resolved = resolver.resolve(placeType, placeRefId);

		assertThat(resolved.placeType()).isEqualTo(placeType);
		assertThat(resolved.placeRefId()).isEqualTo(placeRefId);
		assertThat(resolved.name()).isEqualTo(name);
		assertThat(resolved.category()).isEqualTo(category);
		assertThat(resolved.point()).isEqualTo(new GeoPointDto(lat, lng));
	}

	@ParameterizedTest(name = "AC-E21: {0} 의 FakeCandidateSearch 후보와 5개 필드가 같다")
	@EnumSource(ParkName.class)
	void resolvedMatchesCandidatesFromSearch(ParkName region) {
		var candidates = new FakeCandidateSearch().search(withRegion(region)).candidates();

		assertThat(candidates).isNotEmpty().allSatisfy(fromSearch -> {
			PlaceCandidateDto resolved = resolver.resolve(fromSearch.placeType(), fromSearch.placeRefId());
			assertThat(resolved.placeType()).isEqualTo(fromSearch.placeType());
			assertThat(resolved.placeRefId()).isEqualTo(fromSearch.placeRefId());
			assertThat(resolved.name()).isEqualTo(fromSearch.name());
			assertThat(resolved.category()).isEqualTo(fromSearch.category());
			assertThat(resolved.point()).isEqualTo(fromSearch.point());
		});
	}

	@ParameterizedTest(name = "AC-E22: ({0}, {1}) 는 PLACE_NOT_FOUND 다")
	@CsvSource({
			"PARK_COURSE, 999999",
			"LOCAL_POI, 1",
			"LOCAL_POI, 900001",
			"PARK_COURSE, 900002"
	})
	void unknownPlaceThrowsPlaceNotFound(PlaceType placeType, long placeRefId) {
		assertThatThrownBy(() -> resolver.resolve(placeType, placeRefId))
				.isInstanceOfSatisfying(BusinessException.class,
						e -> assertThat(e.errorCode()).isEqualTo(ErrorCode.PLACE_NOT_FOUND));
	}

	@Test
	@DisplayName("AC-E23: placeType 이 null 이면 NullPointerException (PLACE_NOT_FOUND 아님)")
	void nullPlaceTypeIsRejected() {
		assertThatThrownBy(() -> resolver.resolve(null, 900001L)).isInstanceOf(NullPointerException.class);
	}

	@Test
	@DisplayName("AC-E23: placeRefId 가 null 이면 NullPointerException (PLACE_NOT_FOUND 아님)")
	void nullPlaceRefIdIsRejected() {
		assertThatThrownBy(() -> resolver.resolve(PlaceType.PARK_COURSE, null)).isInstanceOf(NullPointerException.class);
	}
}
