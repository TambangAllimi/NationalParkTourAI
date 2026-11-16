package com.npjourney.session.policy;

import com.npjourney.pipeline.dto.ExtractedConditionDto;
import java.util.List;
import java.util.Objects;

/** 병합 결과. applied 는 비어 있던 항목에 채울 값(채울 것만 non-null), conflicts 는 컴포넌트 선언 순서. */
public record ConditionMergeResult(ExtractedConditionDto applied, List<ConditionConflict> conflicts) {

    public ConditionMergeResult {
        Objects.requireNonNull(applied, "applied");
        conflicts = List.copyOf(conflicts);
    }
}
