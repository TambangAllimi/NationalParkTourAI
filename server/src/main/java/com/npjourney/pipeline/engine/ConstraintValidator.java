package com.npjourney.pipeline.engine;

import com.npjourney.pipeline.dto.TimelineDto;
import java.time.OffsetDateTime;

/**
 * 타임라인 제약을 검사한다. 1차 범위는 귀가 마감만.
 */
final class ConstraintValidator {

    boolean meetsReturnDeadline(TimelineDto timeline, OffsetDateTime endTime) {
        throw new UnsupportedOperationException("S4");
    }
}
