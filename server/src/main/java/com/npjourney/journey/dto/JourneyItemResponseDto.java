package com.npjourney.journey.dto;

import com.npjourney.common.embeddable.SourceInfo;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.journey.entity.JourneyItem;
import java.time.OffsetDateTime;

/** 일정 항목(18필드). travelTimeToNextMin 은 마지막 항목에서 null, recommendReason 은 PENDING 이면 null. */
public record JourneyItemResponseDto(
        Long itemId,
        int seqNo,
        PlaceType placeType,
        Long placeRefId,
        String placeName,
        PlaceCategory category,
        Double lat,
        Double lng,
        OffsetDateTime arrivalTime,
        OffsetDateTime departureTime,
        Integer durationMin,
        Integer travelTimeToNextMin,
        boolean travelEstimated,
        boolean completed,
        String recommendReason,
        DataSource source,
        String sourceUrl,
        AddedVia addedVia) {

    /** 엔티티를 항목 응답 DTO 로 변환한다. */
    public static JourneyItemResponseDto from(JourneyItem item) {
        SourceInfo sourceInfo = item.getSourceInfo();
        return new JourneyItemResponseDto(
                item.getItemId(),
                item.getSeqNo(),
                item.getPlaceRef().getPlaceType(),
                item.getPlaceRef().getPlaceRefId(),
                item.getPlaceName(),
                item.getCategory(),
                item.getPoint().getLat(),
                item.getPoint().getLng(),
                ResponseTimes.toSeoul(item.getArrivalTime()),
                ResponseTimes.toSeoul(item.getDepartureTime()),
                item.getDurationMin(),
                item.getTravelTimeToNextMin(),
                item.isTravelEstimated(),
                item.isCompleted(),
                item.getRecommendReason(),
                sourceInfo == null ? null : sourceInfo.getSource(),
                sourceInfo == null ? null : sourceInfo.getSourceUrl(),
                item.getAddedVia());
    }
}
