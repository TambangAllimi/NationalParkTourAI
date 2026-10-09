package com.npjourney.journey.dto;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.enums.TransportType;
import com.npjourney.journey.entity.Journey;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

/**
 * JRN-01 등 Journey 응답(17필드). origin·timing 은 null 허용, 목록은 null 금지(빈 목록 허용).
 * routeEstimated 는 근사치 구간이 하나라도 있으면 true 다.
 */
public record JourneyResponseDto(
        UUID journeyId,
        String title,
        ParkName region,
        JourneyStatus status,
        DurationType durationType,
        TransportType transport,
        LocalDate startDate,
        List<JourneyItemResponseDto> items,
        JourneyEndpointDto origin,
        JourneyTimingDto timing,
        List<RouteSegmentDto> segments,
        boolean routeEstimated,
        ReasonStatus reasonStatus,
        String memo,
        List<GeoPointDto> mapRoute,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt) {

    public JourneyResponseDto {
        items = List.copyOf(items);
        segments = List.copyOf(segments);
        mapRoute = List.copyOf(mapRoute);
    }

    /** 엔티티를 응답 DTO 로 변환한다(트랜잭션 안에서 호출, LAZY 연관은 읽지 않는다). */
    public static JourneyResponseDto from(Journey journey) {
        throw new UnsupportedOperationException("S4");
    }
}
