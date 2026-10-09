package com.npjourney.user.dto;

import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.user.entity.UserProfile;
import java.time.OffsetDateTime;

/** USR-02·03 응답이자 USR-04 의 profile. 키는 정확히 7개. */
public record UserProfileResponseDto(
        String userId,
        StaminaLevel staminaLevel,
        String travelStyle,
        String foodPref,
        TransportType mobilityPref,
        String interests,
        OffsetDateTime updatedAt) {

    /** 트랜잭션 안에서, persist(saveAndFlush) 이후에 호출한다. 그 전에는 userId 가 null 이다. */
    public static UserProfileResponseDto from(UserProfile profile) {
        throw new UnsupportedOperationException("S4");
    }

    /** 프로필 행이 없을 때: 7필드 모두 null(userId 포함). */
    public static UserProfileResponseDto empty() {
        throw new UnsupportedOperationException("S4");
    }
}
