package com.npjourney.journey.dto;

import com.npjourney.common.enums.PlaceType;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

/** REPLACE 연산 인자. 장소는 (placeType, placeRefId) 로만 지정하고 이름·좌표는 서버가 채운다. */
public record JourneyItemReplaceRequestDto(
        @NotNull(message = "필수 입력입니다.") PlaceType placeType,
        @NotNull(message = "필수 입력입니다.") @Positive(message = "1 이상이어야 합니다.") Long placeRefId) {
}
