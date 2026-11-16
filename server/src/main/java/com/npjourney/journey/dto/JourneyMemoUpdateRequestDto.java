package com.npjourney.journey.dto;

import jakarta.validation.constraints.Size;

/** JRN-05 요청. memo 는 null 을 허용한다(메모 지우기). 길이는 UTF-16 단위로 센다. */
public record JourneyMemoUpdateRequestDto(@Size(max = 500, message = "메모는 500자 이하여야 합니다.") String memo) {
}
