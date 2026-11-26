package com.npjourney.record.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** STY-03 요청. 값은 그대로 저장한다(strip·정규화 없음). */
public record StoryContentRequestDto(
        @NotBlank(message = "본문을 입력해 주세요.")
        @Size(max = StoryContentRequestDto.MAX_CONTENT_LENGTH, message = "본문은 10000자 이하여야 합니다.")
        String content) {

    static final int MAX_CONTENT_LENGTH = 10000;
}
