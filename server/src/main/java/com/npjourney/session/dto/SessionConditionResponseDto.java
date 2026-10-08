package com.npjourney.session.dto;

import com.fasterxml.jackson.annotation.JsonFormat;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.session.entity.SessionCondition;
import java.time.LocalDate;
import java.time.LocalTime;

/** SES-01·SES-03 공용 응답. 키는 정확히 17개이며 userId·createdAt·refineText 는 넣지 않는다. */
public record SessionConditionResponseDto(
        String sessionId,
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
        WalkLevel maxWalkLevel,
        String travelStyle,
        RestLevel restLevel) {

    /** 트랜잭션 안에서 호출한다. theme 은 LAZY 프록시의 식별자만 읽는다. */
    public static SessionConditionResponseDto from(SessionCondition session) {
        throw new UnsupportedOperationException("S4");
    }
}
