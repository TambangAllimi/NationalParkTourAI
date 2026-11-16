package com.npjourney.user.dto;

import com.npjourney.user.entity.AppUser;

/** USR-01 응답. 게스트에게도 accessToken 을 발급한다. */
public record GuestSessionResponseDto(String userId, boolean guest, String accessToken) {

    public static GuestSessionResponseDto of(AppUser user, String accessToken) {
        return new GuestSessionResponseDto(user.getUserId(), user.isGuest(), accessToken);
    }
}
