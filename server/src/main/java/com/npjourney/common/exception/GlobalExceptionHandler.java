package com.npjourney.common.exception;

import com.npjourney.common.dto.ApiResultDto;
import jakarta.validation.ConstraintViolationException;
import java.util.stream.Collectors;
import lombok.extern.slf4j.Slf4j;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.HttpStatusCode;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.context.request.WebRequest;
import org.springframework.web.servlet.mvc.method.annotation.ResponseEntityExceptionHandler;

/**
 * 모든 예외를 {@link ApiResultDto} 형식으로 바꾼다.
 *
 * <p>Spring MVC 가 던지는 표준 예외(404, 405, 415, 파라미터 오류 등)는 부모 클래스가 알맞은 상태 코드를
 * 정하고, 본문 형식만 {@link #handleExceptionInternal}에서 통일한다. 마지막 {@code Exception} 처리기가
 * 이 표준 예외까지 삼키면 404 가 500 으로 바뀌므로 부모를 상속해 구분한다.
 *
 * <p>{@link IllegalArgumentException} 은 일부러 400 으로 처리하지 않는다. 서버 코드의 버그나 DB 값 이상
 * (예: enum 변환 실패)을 클라이언트 잘못으로 숨기기 때문이다. 입력 오류는 {@link BusinessException}
 * 에 {@link ErrorCode#INVALID_REQUEST} 를 담아 던진다.
 */
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler extends ResponseEntityExceptionHandler {

    @ExceptionHandler(BusinessException.class)
    public ResponseEntity<Object> handleBusiness(BusinessException e) {
        return build(e.errorCode(), e.getMessage());
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<Object> handleConstraintViolation(ConstraintViolationException e) {
        return build(ErrorCode.INVALID_REQUEST, ErrorCode.INVALID_REQUEST.defaultMessage());
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<Object> handleUnexpected(Exception e) {
        log.error("처리되지 않은 예외", e);
        return build(ErrorCode.INTERNAL_ERROR, ErrorCode.INTERNAL_ERROR.defaultMessage());
    }

    @Override
    protected ResponseEntity<Object> handleMethodArgumentNotValid(MethodArgumentNotValidException e,
            HttpHeaders headers, HttpStatusCode status, WebRequest request) {
        String message = e.getBindingResult().getFieldErrors().stream()
                .map(error -> error.getField() + ": " + error.getDefaultMessage())
                .collect(Collectors.joining(", "));
        String resolved = message.isBlank() ? ErrorCode.INVALID_REQUEST.defaultMessage() : message;
        return build(ErrorCode.INVALID_REQUEST, resolved);
    }

    @Override
    protected ResponseEntity<Object> handleExceptionInternal(Exception e, Object body, HttpHeaders headers,
            HttpStatusCode status, WebRequest request) {
        ErrorCode code = codeFor(status);
        if (status.is5xxServerError()) {
            log.error("Spring MVC 서버 오류 ({})", status.value(), e);
        }
        return ResponseEntity.status(status).headers(headers)
                .body(ApiResultDto.fail(code.name(), code.defaultMessage()));
    }

    private static ErrorCode codeFor(HttpStatusCode status) {
        if (status.value() == HttpStatus.NOT_FOUND.value()) {
            return ErrorCode.RESOURCE_NOT_FOUND;
        }
        if (status.value() == HttpStatus.METHOD_NOT_ALLOWED.value()) {
            return ErrorCode.METHOD_NOT_ALLOWED;
        }
        if (status.value() == HttpStatus.UNSUPPORTED_MEDIA_TYPE.value()) {
            return ErrorCode.UNSUPPORTED_MEDIA_TYPE;
        }
        return status.is5xxServerError() ? ErrorCode.INTERNAL_ERROR : ErrorCode.INVALID_REQUEST;
    }

    private static ResponseEntity<Object> build(ErrorCode code, String message) {
        return ResponseEntity.status(code.status()).body(ApiResultDto.fail(code.name(), message));
    }
}
