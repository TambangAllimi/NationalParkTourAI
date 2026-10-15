package com.npjourney.journey.dto;

import com.npjourney.common.enums.EditType;
import java.util.List;

/**
 * 편집 적용(쓰기 단계)의 입력(내부용). baseFingerprint 는 읽기 단계의 값이고 items 는 최종 순서(seqNo = 인덱스 + 1)다.
 * removedByRemoveOp 는 REMOVE 연산으로 사라진 itemId 이며 event_log 대상이다.
 */
public record EditCommit(
        String baseFingerprint,
        EditType editType,
        List<EditCommitItem> items,
        Integer originTravelMin,
        boolean originTravelEstimated,
        Integer returnTravelMin,
        boolean returnTravelEstimated,
        int firstChangedIndex,
        List<Long> removedByRemoveOp) {

    public EditCommit {
        items = List.copyOf(items);
        removedByRemoveOp = List.copyOf(removedByRemoveOp);
    }
}
