package com.npjourney.user.controller;

import com.npjourney.common.dto.ApiResultDto;
import com.npjourney.session.dto.SessionPrefillResponseDto;
import com.npjourney.session.service.SessionConditionService;
import com.npjourney.user.dto.GuestSessionResponseDto;
import com.npjourney.user.dto.UserProfileRequestDto;
import com.npjourney.user.dto.UserProfileResponseDto;
import com.npjourney.user.service.UserProfileService;
import com.npjourney.user.service.UserService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;
    private final UserProfileService userProfileService;
    private final SessionConditionService sessionConditionService;

    /** USR-01 게스트 발급: 공개, 요청 body 와 Authorization 헤더를 사용하지 않는다. */
    @PostMapping("/guest")
    public ResponseEntity<ApiResultDto<GuestSessionResponseDto>> createGuest() {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResultDto.ok(userService.createGuest()));
    }

    /** USR-02 프로필 조회: 본인만. 행이 없으면 모든 필드가 null 인 200. */
    @GetMapping("/{userId}/profile")
    public ApiResultDto<UserProfileResponseDto> getProfile(@PathVariable String userId) {
        return ApiResultDto.ok(userProfileService.get(userId));
    }

    /** USR-03 프로필 upsert(전체 교체): 본인만. 200. */
    @PutMapping("/{userId}/profile")
    public ApiResultDto<UserProfileResponseDto> putProfile(
            @PathVariable String userId,
            @Valid @RequestBody UserProfileRequestDto request) {
        return ApiResultDto.ok(userProfileService.upsert(userId, request));
    }

    /** USR-04 재방문 프리필: 본인만. profile + lastSession. */
    @GetMapping("/{userId}/prefill")
    public ApiResultDto<SessionPrefillResponseDto> getPrefill(@PathVariable String userId) {
        return ApiResultDto.ok(sessionConditionService.prefill(userId));
    }
}
