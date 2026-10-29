package com.npjourney.record.dto;

import jakarta.validation.constraints.Size;

/** STY-05 요청. null 이면 일기를 지운다. 값은 그대로 저장한다. */
public record StoryDiaryRequestDto(
        @Size(max = StoryDiaryRequestDto.MAX_DIARY_LENGTH, message = "일기는 10000자 이하여야 합니다.")
        String diaryContent) {

    static final int MAX_DIARY_LENGTH = 10000;
}
