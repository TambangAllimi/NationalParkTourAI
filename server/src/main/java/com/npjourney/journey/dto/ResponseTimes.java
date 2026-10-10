package com.npjourney.journey.dto;

import java.time.OffsetDateTime;

/** 응답 시각을 같은 순간의 Asia/Seoul(+09:00) 오프셋으로 맞춘다. DTO 변환 계층 전용. */
final class ResponseTimes {

    private ResponseTimes() {
    }

    static OffsetDateTime toSeoul(OffsetDateTime time) {
        throw new UnsupportedOperationException("S4");
    }
}
