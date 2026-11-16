package com.npjourney.journey.dto;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.util.List;

/**
 * EDT-01·02 요청. 연산은 배열 순서대로 적용한다.
 * 오류 응답은 "{field}: {message}" 형식이므로 메시지에는 필드명을 넣지 않는다.
 */
public record JourneyEditRequestDto(
        @NotNull(message = JourneyEditRequestDto.OPERATIONS_COUNT_MESSAGE)
        @Size(min = 1, max = 20, message = JourneyEditRequestDto.OPERATIONS_COUNT_MESSAGE)
        List<@NotNull(message = "필수 입력입니다.") @Valid JourneyEditOperationDto> operations) {

    static final String OPERATIONS_COUNT_MESSAGE = "편집 연산은 1건 이상 20건 이하여야 합니다.";
}
