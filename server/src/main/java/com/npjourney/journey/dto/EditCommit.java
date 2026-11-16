package com.npjourney.journey.dto;

import com.npjourney.common.enums.EditType;
import com.npjourney.common.enums.ReplanReason;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 편집 적용(쓰기 단계)의 입력(내부용). baseFingerprint 는 읽기 단계의 값이고 items 는 최종 순서(seqNo = 인덱스 + 1)다.
 * removedByRemoveOp 는 REMOVE 연산으로 사라진 itemId 이며 event_log 대상이다.
 * reasonCodes·reasonText·departureTime 은 재계획만 채운다(null reasonCodes 는 빈 목록,
 * departureTime null 은 출발 시각 불변). 편집 호출부는 9인자 생성자를 쓴다.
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
        List<Long> removedByRemoveOp,
        List<ReplanReason> reasonCodes,
        String reasonText,
        OffsetDateTime departureTime) {

    public EditCommit {
        items = List.copyOf(items);
        removedByRemoveOp = List.copyOf(removedByRemoveOp);
        reasonCodes = reasonCodes == null ? List.of() : List.copyOf(reasonCodes);
    }

    /** 편집용: 사유 코드 없음, 자유 텍스트 없음, 출발 시각 불변. */
    public EditCommit(String baseFingerprint, EditType editType, List<EditCommitItem> items,
            Integer originTravelMin, boolean originTravelEstimated, Integer returnTravelMin,
            boolean returnTravelEstimated, int firstChangedIndex, List<Long> removedByRemoveOp) {
        this(baseFingerprint, editType, items, originTravelMin, originTravelEstimated, returnTravelMin,
                returnTravelEstimated, firstChangedIndex, removedByRemoveOp, List.of(), null, null);
    }
}
