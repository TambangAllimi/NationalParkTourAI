package com.npjourney.auth.service;

import com.npjourney.auth.dto.AuthLoginRequestDto;
import com.npjourney.auth.dto.AuthMeResponseDto;
import com.npjourney.auth.dto.AuthResponseDto;
import com.npjourney.auth.dto.AuthSignupRequestDto;
import com.npjourney.auth.security.JwtTokenProvider;
import com.npjourney.user.repository.AppUserRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회원가입·게스트 승격(AUTH-01), 로그인(AUTH-02), 내 정보(AUTH-03). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuthService {

    private final AppUserRepository appUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;

    /**
     * @param callerUserId 토큰의 sub. 토큰이 없으면 null(신규 가입), 있으면 DB 상태로 승격 여부를 판단한다.
     */
    @Transactional
    public AuthResponseDto signup(AuthSignupRequestDto request, String callerUserId) {
        throw new UnsupportedOperationException("not implemented");
    }

    public AuthResponseDto login(AuthLoginRequestDto request) {
        throw new UnsupportedOperationException("not implemented");
    }

    public AuthMeResponseDto me(String userId) {
        throw new UnsupportedOperationException("not implemented");
    }
}
