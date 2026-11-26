package com.npjourney.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** AUTH-02 요청. 가입 정책을 노출하지 않도록 형식 규칙 없이 길이 상한만 둔다. */
public record AuthLoginRequestDto(

        @NotBlank(message = "필수 입력입니다.")
        @Size(max = 20, message = "허용 길이를 초과했습니다.")
        String loginId,

        @NotBlank(message = "필수 입력입니다.")
        @Size(max = 64, message = "허용 길이를 초과했습니다.")
        String password) {

    /** record 기본 toString 은 password 를 출력하므로 가린다. */
    @Override
    public String toString() {
        return "AuthLoginRequestDto[loginId=" + loginId + ", password=****]";
    }
}
