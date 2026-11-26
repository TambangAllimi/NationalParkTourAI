package com.npjourney.journey.dto;

import com.npjourney.common.enums.PlaceType;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/**
 * ADD 연산 인자. afterSeqNo 번째 항목 뒤에 넣는다(0 이면 맨 앞).
 * 누락을 0 으로 받지 않으려고 afterSeqNo 는 래퍼 타입이다.
 */
public record JourneyItemAddRequestDto(
        @NotNull(message = "필수 입력입니다.") PlaceType placeType,
        @NotNull(message = "필수 입력입니다.") @Positive(message = "1 이상이어야 합니다.") Long placeRefId,
        @NotNull(message = "필수 입력입니다.") @Min(value = 0, message = "0 이상이어야 합니다.") Integer afterSeqNo) {
}
