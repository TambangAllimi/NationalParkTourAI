package com.npjourney.pipeline.dto;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.Difficulty;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import java.util.Objects;

/**
 * 코스(PARK_COURSE)·POI(LOCAL_POI)를 같은 모양으로 다루는 후보 스냅샷. (placeType, placeRefId) 가 식별자다.
 * score 는 평점 가중치를 곱하기 전 값이다.
 */
public record PlaceCandidateDto(
        PlaceType placeType,
        Long placeRefId,
        String name,
        PlaceCategory category,
        GeoPointDto point,
        DataSource source,
        String sourceUrl,
        Integer stayMin,
        Difficulty difficulty,
        Integer durationMin,
        String tags,
        double score) {

    public PlaceCandidateDto {
        Objects.requireNonNull(placeType, "placeType");
        Objects.requireNonNull(placeRefId, "placeRefId");
        Objects.requireNonNull(name, "name");
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(point, "point");
    }
}
