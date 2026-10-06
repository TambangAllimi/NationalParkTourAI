package com.npjourney.auth.controller;

import com.npjourney.auth.dto.AuthLoginRequestDto;
import com.npjourney.auth.dto.AuthMeResponseDto;
import com.npjourney.auth.dto.AuthResponseDto;
import com.npjourney.auth.dto.AuthSignupRequestDto;
import com.npjourney.auth.service.AuthService;
import com.npjourney.common.dto.ApiResultDto;
import com.npjourney.common.security.CurrentUserProvider;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/auth")
@RequiredArgsConstructor
public class AuthController {

    private final AuthService authService;
    private final CurrentUserProvider currentUserProvider;

    /** AUTH-01 회원가입·게스트 승격: 공개(선택적 토큰). 토큰이 없으면 jwt 는 null 이다. */
    @PostMapping("/signup")
    public ResponseEntity<ApiResultDto<AuthResponseDto>> signup(
            @Valid @RequestBody AuthSignupRequestDto request,
            @AuthenticationPrincipal Jwt jwt) {
        String callerUserId = jwt == null ? null : jwt.getSubject();
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(ApiResultDto.ok(authService.signup(request, callerUserId)));
    }

    /** AUTH-02 로그인: 공개(토큰 무시). */
    @PostMapping("/login")
    public ApiResultDto<AuthResponseDto> login(@Valid @RequestBody AuthLoginRequestDto request) {
        return ApiResultDto.ok(authService.login(request));
    }

    /** AUTH-03 내 정보: 유효한 토큰 필요(게스트 허용). */
    @GetMapping("/me")
    public ApiResultDto<AuthMeResponseDto> me() {
        return ApiResultDto.ok(authService.me(currentUserProvider.require().userId()));
    }
}
