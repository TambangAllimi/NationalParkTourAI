package com.npjourney.record.dto;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;

/** STY-04 요청. 두 값 모두 null 허용(null 이면 그 칸을 지운다). */
public record StoryRatingRequestDto(
        @Min(value = StoryRatingRequestDto.MIN_RATING, message = "1에서 5 사이여야 합니다.")
        @Max(value = StoryRatingRequestDto.MAX_RATING, message = "1에서 5 사이여야 합니다.")
        Integer rating,
        Boolean reuseIntent) {

    static final int MIN_RATING = 1;
    static final int MAX_RATING = 5;
}
