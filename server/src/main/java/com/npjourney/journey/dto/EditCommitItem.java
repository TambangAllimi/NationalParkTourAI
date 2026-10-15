package com.npjourney.journey.dto;

import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import java.time.OffsetDateTime;

/**
 * 쓰기 단계가 저장할 최종 일정의 한 줄(내부용). keptItemId 가 null 이면 새 행이다.
 * 장소 스냅샷과 시각은 계산 단계가 정한 값이며 요청에서 받은 값이 아니다.
 */
public record EditCommitItem(
        Long keptItemId,
        PlaceType placeType,
        Long placeRefId,
        String placeName,
        PlaceCategory category,
        double lat,
        double lng,
        DataSource source,
        String sourceUrl,
        AddedVia addedVia,
        OffsetDateTime arrivalTime,
        OffsetDateTime departureTime,
        Integer durationMin,
        Integer travelTimeToNextMin,
        boolean travelEstimated) {
}
