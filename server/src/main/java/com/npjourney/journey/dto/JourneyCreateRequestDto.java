package com.npjourney.journey.dto;

import jakarta.validation.constraints.NotBlank;

/** JRN-01 요청. 형식(UUID 여부)은 검사하지 않는다(없으면 404). */
public record JourneyCreateRequestDto(@NotBlank String sessionId) {
}
