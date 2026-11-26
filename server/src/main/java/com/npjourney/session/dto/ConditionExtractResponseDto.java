package com.npjourney.session.dto;

import com.fasterxml.jackson.annotation.JsonUnwrapped;

/**
 * SES-02 응답. 키는 정확히 18개: SessionConditionResponseDto 17키(평면) + extractionFailed.
 * 평면 직렬화(@JsonUnwrapped)와 HH:mm 유지는 Jackson 3 에서 검증한다(Handoff AC-L6). 실패하면 17필드 평면 선언으로 바꾼다.
 */
public record ConditionExtractResponseDto(
        @JsonUnwrapped SessionConditionResponseDto condition,
        boolean extractionFailed) {
}
