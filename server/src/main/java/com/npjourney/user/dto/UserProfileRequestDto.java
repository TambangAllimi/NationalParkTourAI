package com.npjourney.user.dto;

import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;

/**
 * USR-03 요청. 5필드 모두 선택이며 PUT 은 전체 교체다(없는 필드는 null 로 저장).
 * enum 형식 오류는 역직렬화 실패로 400. mobilityPref 의 GROUP_BUS 는 v6 에서 삭제되어 TransportType 에 없다.
 */
public record UserProfileRequestDto(
        StaminaLevel staminaLevel,
        String travelStyle,
        String foodPref,
        TransportType mobilityPref,
        String interests) {
}
