package com.npjourney.journey.dto;

import com.npjourney.common.enums.JourneyStatus;
import jakarta.validation.constraints.NotNull;

/** JRN-04 요청. 허용값 밖 문자열은 역직렬화 단계에서 400 이 된다. */
public record JourneyStatusUpdateRequestDto(@NotNull(message = "필수 입력입니다.") JourneyStatus status) {
}
