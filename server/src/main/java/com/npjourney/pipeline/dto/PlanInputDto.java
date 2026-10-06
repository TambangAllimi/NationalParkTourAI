package com.npjourney.pipeline.dto;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * Journey Engine 입력(v6, 11필드; groupMeta 없음).
 * endTime 은 귀가 도착 마감이며, returnPoint 가 null 이면 origin 으로 대체된다.
 */
public record PlanInputDto(
        List<PlaceCandidateDto> candidates,
        GeoPointDto origin,
        OffsetDateTime startTime,
        OffsetDateTime endTime,
        GeoPointDto returnPoint,
        Integer restMin,
        TransportType transport,
        WalkLevel walkLevel,
        StaminaLevel staminaLevel,
        String companion,
        List<TimelineSlotDto> lockedItems) {
}
