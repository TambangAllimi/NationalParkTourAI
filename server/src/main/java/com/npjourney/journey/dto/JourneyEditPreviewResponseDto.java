package com.npjourney.journey.dto;

import java.util.List;

/**
 * EDT-01 응답. items 는 변경 후 일정이고 신규·교체 항목의 itemId 는 null 이다.
 * alternatives 는 마감을 넘길 때만 채우고 아니면 빈 목록이다(null 금지).
 */
public record JourneyEditPreviewResponseDto(
        List<JourneyItemResponseDto> items,
        JourneyTimingDto before,
        JourneyTimingDto after,
        int deltaReturnMin,
        boolean overAvailableTime,
        List<ReplacementCandidateResponseDto> alternatives) {

    public JourneyEditPreviewResponseDto {
        items = List.copyOf(items);
        alternatives = List.copyOf(alternatives);
    }
}
