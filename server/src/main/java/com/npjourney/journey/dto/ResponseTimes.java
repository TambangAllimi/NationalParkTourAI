package com.npjourney.journey.dto;

import java.time.OffsetDateTime;
import java.time.ZoneId;

/** 응답 시각을 같은 순간의 Asia/Seoul(+09:00) 오프셋으로 맞춘다. DTO 변환 계층 전용. */
final class ResponseTimes {

    private static final ZoneId SEOUL = ZoneId.of("Asia/Seoul");

    private ResponseTimes() {
    }

    static OffsetDateTime toSeoul(OffsetDateTime time) {
        return time == null ? null : time.atZoneSameInstant(SEOUL).toOffsetDateTime();
    }
}
