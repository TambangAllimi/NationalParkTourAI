package com.npjourney.session.dto;

import com.npjourney.user.dto.UserProfileResponseDto;

/** USR-04 응답. 키는 정확히 2개. profile 은 행이 없어도 null 이 아니고(7필드 모두 null), lastSession 은 세션이 없으면 null. */
public record SessionPrefillResponseDto(
        UserProfileResponseDto profile,
        SessionConditionResponseDto lastSession) {
}
