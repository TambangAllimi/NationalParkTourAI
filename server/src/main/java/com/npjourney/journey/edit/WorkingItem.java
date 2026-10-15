package com.npjourney.journey.edit;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import java.time.OffsetDateTime;

/**
 * 작업 목록의 한 항목(불변). 연산이 적용될 때마다 새 목록이 만들어지고 위치는 목록 인덱스다.
 * key 는 저장된 itemId 이며 신규(ADDED)는 null, REPLACED 는 교체 전 itemId 를 유지한다.
 * durationMin 이 null 이면 체류 정책 값을 쓴다.
 */
public record WorkingItem(
        Long key,
        Kind kind,
        PlaceType placeType,
        Long placeRefId,
        String placeName,
        PlaceCategory category,
        GeoPointDto point,
        DataSource source,
        String sourceUrl,
        Integer durationMin,
        boolean completed,
        String recommendReason,
        AddedVia addedVia,
        OffsetDateTime arrivalTime,
        OffsetDateTime departureTime,
        Integer travelTimeToNextMin,
        boolean travelEstimated) {

    private static final double NO_SCORE = 0.0;

    /** 저장된 항목과의 관계. */
    public enum Kind {
        KEPT,
        REPLACED,
        ADDED
    }

    /** 시각 배정 입력으로 쓸 후보 스냅샷. score 는 의미가 없다. */
    public PlaceCandidateDto toCandidate() {
        return new PlaceCandidateDto(placeType, placeRefId, placeName, category, point, source, sourceUrl, null, null,
                durationMin, null, NO_SCORE);
    }
}
