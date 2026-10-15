package com.npjourney.journey.edit;

import com.npjourney.journey.dto.JourneyItemResponseDto;

/** JRN-06 판정 결과. 해당하는 항목이 없으면 각각 null 이다. */
public record LiveSelection(JourneyItemResponseDto current, JourneyItemResponseDto next) {
}
