package com.npjourney.journey.edit;

import com.npjourney.journey.dto.JourneyItemResponseDto;
import java.time.OffsetDateTime;
import java.util.List;

/** JRN-06 의 현재·다음 항목 판정(순수 함수, 시계를 모른다). */
public final class LiveItemSelector {

    private LiveItemSelector() {
    }

    /**
     * 미완료이고 도착·출발 시각이 모두 있는 항목 중, arrival 이 now 이하이고 now 가 departure 보다 이른 첫 항목이
     * current, arrival 이 now 보다 늦은 첫 항목이 next 다. itemsBySeqNo 는 seqNo 오름차순이다.
     */
    public static LiveSelection select(List<JourneyItemResponseDto> itemsBySeqNo, OffsetDateTime now) {
        throw new UnsupportedOperationException("edit: S4 에서 구현");
    }
}
