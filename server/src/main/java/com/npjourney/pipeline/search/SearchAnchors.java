package com.npjourney.pipeline.search;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.ParkName;
import java.util.Map;

/**
 * 코스 후보가 없을 때 POI 반경 검색의 기준이 되는 권역 대표 좌표.
 * pipeline.orchestration.RegionAnchors 와 같은 값이다(값을 바꾸면 두 곳을 함께 바꾼다).
 */
final class SearchAnchors {

    private static final Map<ParkName, GeoPointDto> POINTS = Map.of(
            ParkName.NAEJANGSAN, new GeoPointDto(35.4880, 126.8860),
            ParkName.DEOGYUSAN, new GeoPointDto(35.8640, 127.7420));

    private SearchAnchors() {
    }

    static GeoPointDto pointOf(ParkName park) {
        return POINTS.get(park);
    }
}
