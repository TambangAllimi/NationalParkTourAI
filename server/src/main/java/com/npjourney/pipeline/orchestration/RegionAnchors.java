package com.npjourney.pipeline.orchestration;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.ParkName;
import java.util.Map;

/** 출발지를 알 수 없을 때 쓰는 권역별 대표 이름·좌표(대략값 가정). */
final class RegionAnchors {

    private static final Map<ParkName, String> NAMES = Map.of(
            ParkName.NAEJANGSAN, "내장산 국립공원",
            ParkName.DEOGYUSAN, "덕유산 국립공원");

    private static final Map<ParkName, GeoPointDto> POINTS = Map.of(
            ParkName.NAEJANGSAN, new GeoPointDto(35.4880, 126.8860),
            ParkName.DEOGYUSAN, new GeoPointDto(35.8640, 127.7420));

    private RegionAnchors() {
    }

    static GeoPointDto pointOf(ParkName region) {
        return POINTS.get(region);
    }

    static String nameOf(ParkName region) {
        return NAMES.get(region);
    }
}
