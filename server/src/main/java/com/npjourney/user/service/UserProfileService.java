package com.npjourney.user.service;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.user.dto.UserProfileRequestDto;
import com.npjourney.user.dto.UserProfileResponseDto;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.entity.UserProfile;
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
        if (!appUserRepository.existsById(userId)) {
            throw new BusinessException(ErrorCode.USER_NOT_FOUND);
        }
        currentUserProvider.assertOwner(userId);
        return userProfileRepository.findById(userId)
                .map(UserProfileResponseDto::from)
                .orElseGet(UserProfileResponseDto::empty);
    }

    /** USR-03: 사용자 조회(404) → 소유권(403) → 없으면 생성 → 5필드 전체 교체 → saveAndFlush → 응답. */
    @Transactional
    public UserProfileResponseDto upsert(String userId, UserProfileRequestDto request) {
        AppUser user = appUserRepository.findById(userId)
                .orElseThrow(() -> new BusinessException(ErrorCode.USER_NOT_FOUND));
        currentUserProvider.assertOwner(userId);

        UserProfile profile = userProfileRepository.findById(userId)
                .orElseGet(() -> UserProfile.create(user));
        profile.update(request.staminaLevel(), request.travelStyle(), request.foodPref(),
                request.mobilityPref(), request.interests());
        return UserProfileResponseDto.from(userProfileRepository.saveAndFlush(profile));
    }
}
