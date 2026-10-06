package com.npjourney.auth.dto;

import com.npjourney.user.entity.AppUser;

/** AUTH-03 응답. 게스트는 loginId 가 null 이다. */
public record AuthMeResponseDto(String userId, boolean guest, String loginId) {

    public static AuthMeResponseDto from(AppUser user) {
        return new AuthMeResponseDto(user.getUserId(), user.isGuest(), user.getLoginId());
    }
}
