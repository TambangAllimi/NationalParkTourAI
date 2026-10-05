package com.npjourney.common.enums;

/**
 * 재계획 사유 코드 (DB 변환기 없이 journey_edit_log.reason_codes 에 상수 이름을 콤마로 저장).
 * 사용자가 고르는 것은 앞 3개, DELAY·WEATHER 는 시스템이 판단, UNAVAILABLE 은 후순위.
 * 단체 기능 제거(v6)로 KEEP_GROUP_BUS, SWITCH_INDIVIDUAL 은 없다.
 */
public enum ReplanReason {
    REDUCE_WALK,
    ADD_REST,
    PREFER_TRANSIT,
    DELAY,
    WEATHER,
    UNAVAILABLE
}
