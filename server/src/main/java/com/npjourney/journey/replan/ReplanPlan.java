package com.npjourney.journey.replan;

import com.npjourney.common.enums.ReplanReason;
import com.npjourney.journey.dto.EditCommit;
import com.npjourney.journey.dto.JourneyItemResponseDto;
import com.npjourney.journey.dto.JourneyTimingDto;
import java.util.List;

/**
 * {@link ReplanPlanner#plan} 의 결과(불변). 제안 응답과 확정(쓰기 단계) 입력을 모두 이 값에서 만든다.
 *
 * @param beforeItems 저장된 전체 일정
 * @param afterItems 동결 구간 + 새 구간 전체(새 항목의 itemId 는 null)
 * @param beforeTiming 저장된 타이밍
 * @param afterTiming 재계획 후 타이밍
 * @param codes 사용한 사유 코드(정규화됨)
 * @param reasonText 코드값 템플릿으로 만든 변경 이유 문장
 * @param commit 확정이 그대로 {@code JourneyEditService.commit} 에 넘기는 값
 */
public record ReplanPlan(
        List<JourneyItemResponseDto> beforeItems,
        List<JourneyItemResponseDto> afterItems,
        JourneyTimingDto beforeTiming,
        JourneyTimingDto afterTiming,
        List<ReplanReason> codes,
        String reasonText,
        EditCommit commit) {
}
