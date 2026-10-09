package com.npjourney.user.service;

import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.user.dto.UserProfileRequestDto;
import com.npjourney.user.dto.UserProfileResponseDto;
import com.npjourney.user.repository.AppUserRepository;
import com.npjourney.user.repository.UserProfileRepository;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class UserProfileService {

    private final AppUserRepository appUserRepository;
    private final UserProfileRepository userProfileRepository;
    private final CurrentUserProvider currentUserProvider;

    /** USR-02: 존재(404) → 소유권(403) → 프로필 조회. 행이 없으면 7필드 모두 null. */
    public UserProfileResponseDto get(String userId) {
        throw new UnsupportedOperationException("S4");
    }

    /** USR-03: 사용자 조회(404) → 소유권(403) → 없으면 생성 → 5필드 전체 교체 → saveAndFlush → 응답. */
    @Transactional
    public UserProfileResponseDto upsert(String userId, UserProfileRequestDto request) {
        throw new UnsupportedOperationException("S4");
    }
}
