package com.npjourney.user.policy;

import java.util.List;

/** 종료된 Journey 들의 세션 신호에서 프로필로 승격할 값을 정하는 순수 규칙(결정론, 부작용 없음). */
public final class ProfilePromotionPolicy {

    public static final int PROMOTION_MIN_COUNT = 3;

    private ProfilePromotionPolicy() {
    }

    public static ProfilePromotion decide(List<SessionSignal> completedJourneys) {
        throw new UnsupportedOperationException("not implemented");
    }
}
