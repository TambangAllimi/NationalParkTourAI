package com.npjourney.user.policy;

import com.npjourney.common.enums.TransportType;

/** 종료된 Journey 1건의 세션 조건 중 승격 규칙이 읽는 두 값. 둘 다 null 일 수 있다. */
public record SessionSignal(String travelStyle, TransportType transport) {
}
