package com.npjourney.record.dto;

import jakarta.validation.constraints.NotNull;

/** PHO-03 요청. */
public record PhotoMatchRequestDto(@NotNull(message = "필수 입력입니다.") Long journeyItemId) {
}
