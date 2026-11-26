package com.npjourney.journey.replan;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.ReplanReason;
import java.time.OffsetDateTime;
import java.util.List;

/**
 * 재계획 요청 본문을 검증한 뒤의 값(내부용). 제안·확정 요청 DTO 가 모두 이 값으로 변환된다.
 *
 * @param explicitCodes 요청이 명시한 사유 코드(없으면 빈 목록, UNAVAILABLE 없음)
 * @param reasonTextOrNull 사용자 자유 텍스트(trim, 없으면 null)
 * @param currentTime 현재 시각(요청 값 그대로, 계산 전에 Asia/Seoul 로 정규화한다)
 * @param currentPoint 현재 위치
 */
public record ReplanInput(
        List<ReplanReason> explicitCodes,
        String reasonTextOrNull,
        OffsetDateTime currentTime,
        GeoPointDto currentPoint) {

    public ReplanInput {
        explicitCodes = List.copyOf(explicitCodes);
    }
}
