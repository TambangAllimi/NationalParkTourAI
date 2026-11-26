package com.npjourney.common.exception;

import org.springframework.http.HttpStatus;

/**
 * 오류 코드. 슬라이스 병렬 개발 중 충돌을 막기 위해 S0 에서 예상 코드를 모두 등록한다.
 * 새 코드가 필요하면 슬라이스가 직접 고치지 말고 최종 보고의 "통합 요청"에 적는다.
 */
public enum ErrorCode {

    USER_NOT_FOUND(HttpStatus.NOT_FOUND, "사용자를 찾을 수 없습니다."),
    SESSION_NOT_FOUND(HttpStatus.NOT_FOUND, "조건 세션을 찾을 수 없습니다."),
    JOURNEY_NOT_FOUND(HttpStatus.NOT_FOUND, "Journey 를 찾을 수 없습니다."),
    JOURNEY_ITEM_NOT_FOUND(HttpStatus.NOT_FOUND, "일정 항목을 찾을 수 없습니다."),
    PLACE_NOT_FOUND(HttpStatus.NOT_FOUND, "장소를 찾을 수 없습니다."),
    THEME_NOT_FOUND(HttpStatus.NOT_FOUND, "테마를 찾을 수 없습니다."),
    PHOTO_NOT_FOUND(HttpStatus.NOT_FOUND, "사진을 찾을 수 없습니다."),
    TRAVEL_STORY_NOT_FOUND(HttpStatus.NOT_FOUND, "여행기를 찾을 수 없습니다."),

    INVALID_REQUEST(HttpStatus.BAD_REQUEST, "요청 값이 올바르지 않습니다."),
    RESOURCE_NOT_FOUND(HttpStatus.NOT_FOUND, "요청한 경로를 찾을 수 없습니다."),
    METHOD_NOT_ALLOWED(HttpStatus.METHOD_NOT_ALLOWED, "허용되지 않은 요청 방식입니다."),
    UNSUPPORTED_MEDIA_TYPE(HttpStatus.UNSUPPORTED_MEDIA_TYPE, "지원하지 않는 요청 형식입니다."),

    UNAUTHORIZED(HttpStatus.UNAUTHORIZED, "인증이 필요합니다."),
    INVALID_CREDENTIALS(HttpStatus.UNAUTHORIZED, "아이디 또는 비밀번호가 올바르지 않습니다."),
    FORBIDDEN(HttpStatus.FORBIDDEN, "접근 권한이 없습니다."),

    INVALID_STATUS_TRANSITION(HttpStatus.CONFLICT, "허용되지 않는 상태 변경입니다."),
    EDIT_CONFLICT(HttpStatus.CONFLICT, "다른 요청으로 일정이 먼저 변경되었습니다. 새로 불러온 뒤 다시 시도해 주세요."),
    DUPLICATE_STORY(HttpStatus.CONFLICT, "이미 여행기가 있습니다."),
    DUPLICATE_LOGIN_ID(HttpStatus.CONFLICT, "이미 사용 중인 아이디입니다."),

    LLM_CALL_FAILED(HttpStatus.BAD_GATEWAY, "AI 호출에 실패했습니다."),
    ROUTE_CALL_FAILED(HttpStatus.BAD_GATEWAY, "경로 조회에 실패했습니다."),

    INTERNAL_ERROR(HttpStatus.INTERNAL_SERVER_ERROR, "서버 오류가 발생했습니다.");

    private final HttpStatus status;
    private final String defaultMessage;

    ErrorCode(HttpStatus status, String defaultMessage) {
        this.status = status;
        this.defaultMessage = defaultMessage;
    }

    public HttpStatus status() {
        return status;
    }

    public String defaultMessage() {
        return defaultMessage;
    }
}
