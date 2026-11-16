package com.npjourney.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;

/** AUTH-01 요청. 검증 메시지는 입력값을 되풀이하지 않는다. */
public record AuthSignupRequestDto(

        @NotBlank(message = "필수 입력입니다.")
        @Pattern(regexp = AuthSignupRequestDto.LOGIN_ID_REGEX,
                message = "영문, 숫자, 밑줄(_) 4~20자여야 합니다.")
        String loginId,

        @NotBlank(message = "필수 입력입니다.")
        @Pattern(regexp = AuthSignupRequestDto.PASSWORD_REGEX,
                message = "공백 없는 영문·숫자·특수문자 8~64자이며 영문과 숫자를 각각 1자 이상 포함해야 합니다.")
        String password) {

    static final String LOGIN_ID_REGEX = "^[A-Za-z0-9_]{4,20}$";
    static final String PASSWORD_REGEX = "^(?=.*[A-Za-z])(?=.*\\d)[\\x21-\\x7E]{8,64}$";

    /** record 기본 toString 은 password 를 출력하므로 가린다. */
    @Override
    public String toString() {
        return "AuthSignupRequestDto[loginId=" + loginId + ", password=****]";
    }
}
