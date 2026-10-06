package com.npjourney.user.controller;

import com.npjourney.common.dto.ApiResultDto;
import com.npjourney.user.dto.GuestSessionResponseDto;
import com.npjourney.user.service.UserService;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    /** USR-01 게스트 발급: 공개, 요청 body 와 Authorization 헤더를 사용하지 않는다. */
    @PostMapping("/guest")
    public ResponseEntity<ApiResultDto<GuestSessionResponseDto>> createGuest() {
        return ResponseEntity.status(HttpStatus.CREATED).body(ApiResultDto.ok(userService.createGuest()));
    }
}
