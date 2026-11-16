package com.npjourney.auth.security;

import com.npjourney.common.dto.ApiResultDto;
import com.npjourney.common.exception.ErrorCode;
import jakarta.servlet.http.HttpServletResponse;
import java.io.IOException;
import java.io.UncheckedIOException;
import java.nio.charset.StandardCharsets;
import org.springframework.http.MediaType;
import tools.jackson.databind.ObjectMapper;

/** 401·403 을 ApiResultDto JSON 으로 쓴다. 예외의 내부 메시지는 쓰지 않고 ErrorCode 의 고정 메시지만 쓴다. */
final class JsonErrorResponses {

    private JsonErrorResponses() {
    }

    static void write(ObjectMapper objectMapper, HttpServletResponse response, ErrorCode errorCode) {
        response.setStatus(errorCode.status().value());
        response.setContentType(MediaType.APPLICATION_JSON_VALUE);
        response.setCharacterEncoding(StandardCharsets.UTF_8.name());
        byte[] body = objectMapper.writeValueAsBytes(
                ApiResultDto.fail(errorCode.name(), errorCode.defaultMessage()));
        try {
            response.getOutputStream().write(body);
        } catch (IOException e) {
            throw new UncheckedIOException(e);
        }
    }
}
