package com.npjourney.journey.dto;

import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;
import java.util.List;

/** REORDER 연산 인자. 현재 일정의 모든 itemId 를 원하는 순서대로 한 번씩 담는다. */
public record JourneyItemReorderRequestDto(
        @NotEmpty(message = "필수 입력입니다.")
        @Size(max = JourneyItemReorderRequestDto.MAX_ITEM_IDS, message = "50개 이하여야 합니다.")
        List<@NotNull(message = "필수 입력입니다.") @Positive(message = "1 이상이어야 합니다.") Long> orderedItemIds) {

    static final int MAX_ITEM_IDS = 50;
}
