package com.npjourney.auth.service;

import com.npjourney.auth.dto.AuthLoginRequestDto;
import com.npjourney.auth.dto.AuthMeResponseDto;
import com.npjourney.auth.dto.AuthResponseDto;
import com.npjourney.auth.dto.AuthSignupRequestDto;
import com.npjourney.auth.security.JwtTokenProvider;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.repository.AppUserRepository;
import java.util.Locale;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 회원가입·게스트 승격(AUTH-01), 로그인(AUTH-02), 내 정보(AUTH-03). */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AuthService {

    private static final String ALREADY_MEMBER_MESSAGE = "이미 회원으로 로그인된 상태입니다.";

    /** 아이디가 없을 때도 BCrypt 비교를 한 번 수행해 응답 시간 차이를 줄이기 위한 더미 해시(strength 10). */
    private static final String DUMMY_HASH =
            new BCryptPasswordEncoder().encode(UUID.randomUUID().toString());

    private final AppUserRepository appUserRepository;
    private final PasswordEncoder passwordEncoder;
    private final JwtTokenProvider jwtTokenProvider;

    /**
     * @param callerUserId 토큰의 sub. 토큰이 없으면 null(신규 가입), 있으면 DB 상태로 승격 여부를 판단한다.
     */
    @Transactional
    public AuthResponseDto signup(AuthSignupRequestDto request, String callerUserId) {
        String loginId = normalize(request.loginId());
        AppUser guest = callerUserId == null ? null : findGuestCaller(callerUserId);
        if (appUserRepository.existsByLoginId(loginId)) {
            throw new BusinessException(ErrorCode.DUPLICATE_LOGIN_ID);
        }
        String passwordHash = passwordEncoder.encode(request.password());
        AppUser member = guest == null
                ? AppUser.createMember(UUID.randomUUID().toString(), loginId, passwordHash)
                : upgrade(guest, loginId, passwordHash);
        AppUser saved = saveOrThrowDuplicate(member);
        return AuthResponseDto.of(saved, jwtTokenProvider.issue(saved.getUserId(), false));
    }

    public AuthResponseDto login(AuthLoginRequestDto request) {
        AppUser user = appUserRepository.findByLoginId(normalize(request.loginId())).orElse(null);
        String storedHash = user == null ? null : user.getPasswordHash();
        boolean matches = passwordEncoder.matches(request.password(), storedHash == null ? DUMMY_HASH : storedHash);
        if (storedHash == null || !matches) {
            throw new BusinessException(ErrorCode.INVALID_CREDENTIALS);
        }
        return AuthResponseDto.of(user, jwtTokenProvider.issue(user.getUserId(), false));
    }

    public AuthMeResponseDto me(String userId) {
        return AuthMeResponseDto.from(appUserRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND)));
    }

    private AppUser findGuestCaller(String callerUserId) {
        AppUser caller = appUserRepository.findById(callerUserId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        if (!caller.isGuest()) {
            throw new BusinessException(ErrorCode.FORBIDDEN, ALREADY_MEMBER_MESSAGE);
        }
        return caller;
    }

    private static AppUser upgrade(AppUser guest, String loginId, String passwordHash) {
        guest.upgradeToMember(loginId, passwordHash);
        return guest;
    }

    /** UNIQUE 위반을 이 메서드 안에서 잡으려고 즉시 flush 한다. */
    private AppUser saveOrThrowDuplicate(AppUser member) {
        try {
            return appUserRepository.saveAndFlush(member);
        } catch (DataIntegrityViolationException e) {
            throw new BusinessException(ErrorCode.DUPLICATE_LOGIN_ID);
        }
    }

    private static String normalize(String loginId) {
        return loginId.toLowerCase(Locale.ROOT);
    }
}
