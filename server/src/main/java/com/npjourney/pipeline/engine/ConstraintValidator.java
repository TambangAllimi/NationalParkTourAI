package com.npjourney.pipeline.engine;

import com.npjourney.pipeline.dto.TimelineDto;
import java.time.OffsetDateTime;

/**
 * 타임라인 제약을 검사한다. 1차 범위는 귀가 마감만.
 */
final class ConstraintValidator {

    /** 귀가 도착이 마감과 같거나 이르면 만족한다(순간 비교라 오프셋이 달라도 된다). */
    boolean meetsReturnDeadline(TimelineDto timeline, OffsetDateTime endTime) {
        return !timeline.returnArrival().isAfter(endTime);
    }
}
