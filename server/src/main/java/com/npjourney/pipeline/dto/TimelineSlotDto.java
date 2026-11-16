package com.npjourney.pipeline.dto;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import java.time.OffsetDateTime;
import java.util.Objects;

/** 타임라인의 한 장소 슬롯. seqNo 는 1부터, 마지막 슬롯의 travelToNextMin 은 null 이다. */
public record TimelineSlotDto(
        int seqNo,
        PlaceType placeType,
        Long placeRefId,
        String placeName,
        PlaceCategory category,
        GeoPointDto point,
        OffsetDateTime arrival,
        OffsetDateTime departure,
        int stayMin,
        Integer travelToNextMin,
        boolean travelEstimated,
        DataSource source,
        String sourceUrl) {

    public TimelineSlotDto {
        Objects.requireNonNull(placeType, "placeType");
        Objects.requireNonNull(placeRefId, "placeRefId");
        Objects.requireNonNull(placeName, "placeName");
        Objects.requireNonNull(category, "category");
        Objects.requireNonNull(point, "point");
        Objects.requireNonNull(arrival, "arrival");
        Objects.requireNonNull(departure, "departure");
    }
}
