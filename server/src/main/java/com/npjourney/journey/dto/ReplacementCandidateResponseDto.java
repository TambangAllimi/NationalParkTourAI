package com.npjourney.journey.dto;

import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;

/** EDT-03 대체 후보·EDT-01 alternatives 의 원소(8필드). 후보 스냅샷 값이며 출처를 항상 포함한다. */
public record ReplacementCandidateResponseDto(
        PlaceType placeType,
        Long placeRefId,
        String placeName,
        PlaceCategory category,
        Double lat,
        Double lng,
        DataSource source,
        String sourceUrl) {
}
