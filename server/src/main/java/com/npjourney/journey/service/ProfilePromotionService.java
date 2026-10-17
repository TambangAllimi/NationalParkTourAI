package com.npjourney.journey.service;

import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.user.entity.AppUser;
import com.npjourney.user.entity.UserProfile;
import com.npjourney.user.policy.ProfilePromotion;
import com.npjourney.user.policy.ProfilePromotionPolicy;
import com.npjourney.user.policy.SessionSignal;
import com.npjourney.user.repository.AppUserRepository;
import com.npjourney.user.repository.UserProfileRepository;
import java.util.List;
import java.util.Optional;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;

/** 종료된 Journey 들의 세션 조건에서 반복된 값을 user_profile 로 승격한다(F02). 조회·반영만 하고 규칙은 정책에 맡긴다. */
@Slf4j
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class ProfilePromotionService {

    private final AppUserRepository appUserRepository;
    private final UserProfileRepository userProfileRepository;
    private final JourneyRepository journeyRepository;

    /** 승격을 시도하고 프로필에 반영됐으면 true. 커밋 후 호출되므로 새 트랜잭션이다. */
    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public boolean promote(String userId) {
        Optional<AppUser> lockedUser = appUserRepository.lockByUserId(userId);
        if (lockedUser.isEmpty()) {
            return false;
        }
        List<SessionSignal> signals = journeyRepository.findSessionSignalsByUserIdAndStatus(userId,
                JourneyStatus.COMPLETED);
        ProfilePromotion promotion = ProfilePromotionPolicy.decide(signals);
        if (promotion.isEmpty()) {
            return false;
        }
        UserProfile profile = userProfileRepository.findById(userId)
                .orElseGet(() -> UserProfile.create(lockedUser.get()));
        if (!profile.applyPromotion(promotion.travelStyleTags(), promotion.mobilityPref())) {
            return false;
        }
        userProfileRepository.save(profile);
        return true;
    }
}
