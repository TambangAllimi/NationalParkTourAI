package com.npjourney.journey.edit;

import com.npjourney.journey.dto.JourneyEditOperationDto;
import java.util.List;

/** 작업 목록에 연산 1건을 적용해 새 목록을 만든다(순수 함수, DB·포트·시계를 모른다). */
public final class EditOperationApplier {

    private EditOperationApplier() {
    }

    /**
     * @param working 현재 작업 목록(불변, 수정하지 않는다)
     * @param frozenCount 완료 접두 구간의 길이(마지막 완료 항목의 인덱스 + 1, 없으면 0)
     * @param op 적용할 연산
     * @param lookup ADD·REPLACE 대상 장소 조회
     * @return 연산이 적용된 새 목록
     */
    public static List<WorkingItem> apply(List<WorkingItem> working, int frozenCount, JourneyEditOperationDto op,
            PlaceLookup lookup) {
        throw new UnsupportedOperationException("edit: S4 에서 구현");
    }
}
