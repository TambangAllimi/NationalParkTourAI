package com.npjourney.session.controller;

import com.npjourney.common.dto.ApiResultDto;
import com.npjourney.session.dto.SessionConditionRequestDto;
import com.npjourney.session.dto.SessionConditionResponseDto;
import com.npjourney.session.service.SessionConditionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/sessions")
@RequiredArgsConstructor
public class SessionController {

    private final SessionConditionService sessionConditionService;

    /** SES-01 조건 폼 저장: 유효한 토큰 필요(게스트 허용). */
    @PostMapping
    public ResponseEntity<ApiResultDto<SessionConditionResponseDto>> create(
            @Valid @RequestBody SessionConditionRequestDto request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResultDto.ok(sessionConditionService.saveForm(request)));
    }

    /** SES-03 조건 조회: 본인 소유 세션만. */
    @GetMapping("/{sessionId}")
    public ApiResultDto<SessionConditionResponseDto> get(@PathVariable String sessionId) {
        return ApiResultDto.ok(sessionConditionService.get(sessionId));
    }
}
