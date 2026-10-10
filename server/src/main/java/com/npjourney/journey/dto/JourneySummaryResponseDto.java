package com.npjourney.journey.dto;

import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ParkName;
import java.time.LocalDate;
import java.util.UUID;

/** JRN-03 목록 카드·JRN-04 상태 변경 응답(6필드). 항목 수만 담고 일정 상세는 포함하지 않는다. */
public record JourneySummaryResponseDto(
        UUID journeyId,
        String title,
        ParkName region,
        JourneyStatus status,
        LocalDate startDate,
        int itemCount) {
}
