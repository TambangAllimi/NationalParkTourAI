package com.npjourney.auth.dto;

import com.npjourney.user.entity.AppUser;

/** AUTH-01·02 공용 응답. password, passwordHash 는 담지 않는다. */
public record AuthResponseDto(String userId, boolean guest, String loginId, String accessToken) {

    public static AuthResponseDto of(AppUser user, String accessToken) {
        return new AuthResponseDto(user.getUserId(), user.isGuest(), user.getLoginId(), accessToken);
    }
}
