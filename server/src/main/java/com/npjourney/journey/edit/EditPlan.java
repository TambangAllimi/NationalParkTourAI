package com.npjourney.journey.edit;

import com.npjourney.common.enums.EditType;
import com.npjourney.journey.dto.JourneyTimingDto;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * EditPlanner 의 계산 결과(불변). 미리보기 응답과 적용(쓰기 단계) 입력을 모두 이 값에서 만든다.
 *
 * @param items 변경 후 일정(seqNo = 인덱스 + 1, 시각 배정 완료)
 * @param before 저장된 타이밍
 * @param after 변경 후 타이밍
 * @param deltaReturnMin 변경 후 귀가 도착 - 변경 전 귀가 도착(분, 음수 가능)
 * @param overAvailableTime 변경 후 귀가 도착이 가용 종료 시각을 넘으면 true
 * @param editType 모든 연산이 ADD 이면 LOCAL_ADD, 아니면 MANUAL_EDIT
 * @param firstChangedIndex 저장된 목록과 처음 달라지는 0 기반 위치(변경 없으면 저장된 항목 수)
 * @param unchanged 순서·장소가 저장된 것과 같으면 true
 * @param removedByRemoveOp REMOVE 연산으로 사라진 itemId(연산 순서)
 * @param baseFingerprint 읽기 단계의 지문
 * @param availableEnd 귀가 도착 마감 시각
 */
public record EditPlan(
        List<WorkingItem> items,
        JourneyTimingDto before,
        JourneyTimingDto after,
        int deltaReturnMin,
        boolean overAvailableTime,
        EditType editType,
        int firstChangedIndex,
        boolean unchanged,
        List<Long> removedByRemoveOp,
        String baseFingerprint,
        OffsetDateTime availableEnd) {

    public EditPlan {
        items = List.copyOf(items);
        removedByRemoveOp = List.copyOf(removedByRemoveOp);
    }
}
