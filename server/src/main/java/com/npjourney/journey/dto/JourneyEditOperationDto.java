package com.npjourney.journey.dto;

import com.npjourney.common.enums.EditOperationType;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * 편집 연산 1건. type 별 필수·금지 필드(교차 필드 검증)는 EditOperationValidator 가 확인한다.
 * REMOVE·REPLACE 는 itemId, REPLACE 는 replace, REORDER 는 reorder, ADD 는 add 를 쓴다.
 */
public record JourneyEditOperationDto(
        @NotNull(message = "필수 입력입니다.") EditOperationType type,
        @Positive(message = "1 이상이어야 합니다.") Long itemId,
        @Valid JourneyItemAddRequestDto add,
        @Valid JourneyItemReplaceRequestDto replace,
        @Valid JourneyItemReorderRequestDto reorder) {
}
