package com.npjourney.journey.replan;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.ReplanReason;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.journey.dto.JourneyEditBase;
import com.npjourney.session.entity.SessionCondition;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * {@link ReplanPlanner#plan} 의 입력(내부용). 제안과 확정이 같은 값을 만들어 같은 계산 함수에 넘긴다.
 *
 * @param base 읽기 단계의 저장된 일정
 * @param session 일정을 만든 세션 조건
 * @param staminaOrNull 사용자 프로필의 체력 수준(없으면 null)
 * @param codes 해석·정규화된 사유 코드(비어 있지 않음, UNAVAILABLE 없음, 선언 순서)
 * @param reasonTextOrNull 사용자 자유 텍스트 원문(없으면 null)
 * @param currentTime 현재 시각
 * @param currentPoint 현재 위치
 */
public record ReplanContext(
        JourneyEditBase base,
        SessionCondition session,
        StaminaLevel staminaOrNull,
        List<ReplanReason> codes,
        String reasonTextOrNull,
        OffsetDateTime currentTime,
        GeoPointDto currentPoint) {
}
