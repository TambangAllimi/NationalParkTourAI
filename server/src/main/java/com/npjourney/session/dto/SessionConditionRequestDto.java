package com.npjourney.session.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import java.time.LocalDate;
import java.time.LocalTime;

/**
 * SES-01 요청(D-3 조건 입력 폼). v6 기준 14필드이며 모두 선택(null 허용)이다.
 * 사용자는 토큰으로 정하므로 userId 를 받지 않는다. 정의되지 않은 필드는 무시된다.
 * 위치·개인 상황 정보가 들어 있으므로 이 객체를 로그로 출력하지 않는다.
 */
public record SessionConditionRequestDto(
        Long themeId,
        ParkName region,
        String purpose,
        String companion,
        String foodPref,
        LocalDate date,
        DurationType durationType,
        String departurePoint,
        Double departureLat,
        Double departureLng,
        @JsonFormat(pattern = "HH:mm") LocalTime availableTimeStart,
        @JsonFormat(pattern = "HH:mm") LocalTime availableTimeEnd,
        TransportType transport,
        WalkLevel maxWalkLevel) {
}
