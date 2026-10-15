package com.npjourney.journey.dto;

import com.npjourney.common.enums.ReplanReason;
import java.util.List;

/**
 * EDT-05 응답(저장 없음). before 는 저장된 전체 일정, after 는 동결 구간 + 새 구간 전체이며 새 항목의 itemId 는 null 이다.
 * reasonText 는 코드값 템플릿 문장이고 요청의 자유 텍스트와 다르다. reasonCodes 는 해석·정규화된 사유로,
 * 확정 요청에 그대로 되돌려 보낸다. 목록은 null 이 아니다.
 */
public record ReplanProposalResponseDto(
        List<JourneyItemResponseDto> before,
        List<JourneyItemResponseDto> after,
        JourneyTimingDto beforeTiming,
        JourneyTimingDto afterTiming,
        String reasonText,
        List<ReplanReason> reasonCodes) {

    public ReplanProposalResponseDto {
        before = List.copyOf(before);
        after = List.copyOf(after);
        reasonCodes = List.copyOf(reasonCodes);
    }
}
