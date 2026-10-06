package com.npjourney.pipeline.dto;

import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;

/**
 * Step A 출력이자 "기입력 필드 전달" 입력. 8필드 모두 nullable 이며 검증하지 않는다(v6: budget 없음).
 */
public record ExtractedConditionDto(
        ParkName region,
        String companion,
        DurationType durationType,
        TransportType transport,
        WalkLevel maxWalkLevel,
        String foodPref,
        String travelStyle,
        RestLevel restLevel) {

    /** 8필드가 모두 null 인 인스턴스. */
    public static ExtractedConditionDto empty() {
        return new ExtractedConditionDto(null, null, null, null, null, null, null, null);
    }
}
