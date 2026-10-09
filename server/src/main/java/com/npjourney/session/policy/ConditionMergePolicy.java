package com.npjourney.session.policy;

import com.npjourney.pipeline.dto.ExtractedConditionDto;

/**
 * Step A 추출 결과를 현재 조건에 병합하는 순수 함수. 폼 값(현재 값)이 있으면 절대 덮어쓰지 않는다.
 * 영속성·Spring 에 의존하지 않는다(ADR-0030).
 */
public final class ConditionMergePolicy {

    private ConditionMergePolicy() {
    }

    /** current·extracted 가 null 이면 ExtractedConditionDto.empty() 로 본다. 입력을 바꾸지 않는다. */
    public static ConditionMergeResult merge(ExtractedConditionDto current, ExtractedConditionDto extracted) {
        throw new UnsupportedOperationException("S4");
    }
}
