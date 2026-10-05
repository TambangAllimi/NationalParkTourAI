package com.npjourney.common.dto;

/** 모든 API 응답 래퍼. 값이 없는 필드는 생략하지 않고 null 로 내려준다. */
public record ApiResultDto<T>(boolean success, T data, ErrorResponseDto error) {

    public static <T> ApiResultDto<T> ok(T data) {
        return new ApiResultDto<>(true, data, null);
    }

    public static <T> ApiResultDto<T> fail(String code, String message) {
        return new ApiResultDto<>(false, null, new ErrorResponseDto(code, message));
    }
}
