package com.npjourney.pipeline.orchestration;

import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.Objects;

/** 일정 날짜와 출발·귀가 마감 시각(+09:00)을 묶은 값. */
public record ScheduleWindow(LocalDate date, OffsetDateTime startTime, OffsetDateTime endTime) {

    public ScheduleWindow {
        Objects.requireNonNull(date, "date");
        Objects.requireNonNull(startTime, "startTime");
        Objects.requireNonNull(endTime, "endTime");
    }
}
