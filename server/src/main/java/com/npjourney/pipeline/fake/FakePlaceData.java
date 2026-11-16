package com.npjourney.pipeline.fake;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.Difficulty;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Fake 가 공유하는 샘플 장소 6곳. 좌표는 권역 인근 근사 상수이며 실제 장소 위치가 아니다.
 * placeRefId 는 실제 시드와 겹치지 않게 900000 이상이다.
 */
final class FakePlaceData {

    private static final PlaceCandidateDto NAEJANGSAN_TRAIL = new PlaceCandidateDto(
            PlaceType.PARK_COURSE, 900001L, "내장산 단풍길 탐방로(샘플)", PlaceCategory.TRAIL,
            new GeoPointDto(35.4890, 126.8890), DataSource.PLAN_A_OFFICIAL, null,
            90, Difficulty.EASY, 90, null, 0.9);

    private static final PlaceCandidateDto NAEJANGSAN_FOOD = new PlaceCandidateDto(
            PlaceType.LOCAL_POI, 900002L, "정읍 한식당(샘플)", PlaceCategory.FOOD,
            new GeoPointDto(35.5000, 126.8800), DataSource.PLAN_B_TEAM, null,
            60, null, null, null, 0.8);

    private static final PlaceCandidateDto NAEJANGSAN_SIGHTSEEING = new PlaceCandidateDto(
            PlaceType.LOCAL_POI, 900003L, "내장호 전망대(샘플)", PlaceCategory.SIGHTSEEING,
            new GeoPointDto(35.4850, 126.8950), DataSource.PLAN_B_PUBLIC, null,
            40, null, null, null, 0.7);

    private static final PlaceCandidateDto DEOGYUSAN_TRAIL = new PlaceCandidateDto(
            PlaceType.PARK_COURSE, 900101L, "덕유산 향적봉 탐방로(샘플)", PlaceCategory.TRAIL,
            new GeoPointDto(35.8604, 127.7466), DataSource.PLAN_A_OFFICIAL, null,
            120, Difficulty.NORMAL, 120, null, 0.9);

    private static final PlaceCandidateDto DEOGYUSAN_FOOD = new PlaceCandidateDto(
            PlaceType.LOCAL_POI, 900102L, "무주 향토식당(샘플)", PlaceCategory.FOOD,
            new GeoPointDto(35.8700, 127.7300), DataSource.PLAN_B_TEAM, null,
            60, null, null, null, 0.8);

    private static final PlaceCandidateDto DEOGYUSAN_SIGHTSEEING = new PlaceCandidateDto(
            PlaceType.LOCAL_POI, 900103L, "덕유산 전망 쉼터(샘플)", PlaceCategory.SIGHTSEEING,
            new GeoPointDto(35.8650, 127.7400), DataSource.PLAN_B_PUBLIC, null,
            40, null, null, null, 0.7);

    // 권역별 목록 순서가 곧 TRAIL → FOOD → SIGHTSEEING 응답 순서다.
    private static final Map<ParkName, List<PlaceCandidateDto>> BY_REGION = Map.of(
            ParkName.NAEJANGSAN, List.of(NAEJANGSAN_TRAIL, NAEJANGSAN_FOOD, NAEJANGSAN_SIGHTSEEING),
            ParkName.DEOGYUSAN, List.of(DEOGYUSAN_TRAIL, DEOGYUSAN_FOOD, DEOGYUSAN_SIGHTSEEING));

    private static final List<PlaceCandidateDto> ALL = BY_REGION.values().stream()
            .flatMap(List::stream)
            .toList();

    private FakePlaceData() {
    }

    static List<PlaceCandidateDto> candidatesOf(ParkName region) {
        return BY_REGION.getOrDefault(region, List.of());
    }

    static Optional<PlaceCandidateDto> find(PlaceType placeType, Long placeRefId) {
        return ALL.stream()
                .filter(place -> place.placeType() == placeType && place.placeRefId().equals(placeRefId))
                .findFirst();
    }
}
