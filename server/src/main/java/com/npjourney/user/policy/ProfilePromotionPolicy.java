package com.npjourney.user.policy;

import com.npjourney.common.enums.TransportType;
import java.util.ArrayList;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;

/** 종료된 Journey 들의 세션 신호에서 프로필로 승격할 값을 정하는 순수 규칙(결정론, 부작용 없음). */
public final class ProfilePromotionPolicy {

    public static final int PROMOTION_MIN_COUNT = 3;

    private static final String TAG_SEPARATOR = ",";

    private ProfilePromotionPolicy() {
    }

    /** 입력 순서와 무관하다. 입력이 null 이거나 비면, 또는 기준에 닿은 값이 없으면 none() 이다. */
    public static ProfilePromotion decide(List<SessionSignal> completedJourneys) {
        if (completedJourneys == null || completedJourneys.isEmpty()) {
            return ProfilePromotion.none();
        }
        List<SessionSignal> signals = completedJourneys.stream().filter(Objects::nonNull).toList();
        ProfilePromotion promotion = new ProfilePromotion(repeatedTagsOf(signals), repeatedTransportOf(signals));
        return promotion.isEmpty() ? ProfilePromotion.none() : promotion;
    }

    /** 태그를 Journey 당 1회로 세어 기준 이상인 것을 횟수 내림차순, 같으면 문자열 오름차순으로 돌려준다. */
    private static List<String> repeatedTagsOf(List<SessionSignal> signals) {
        Map<String, Integer> journeyCountByTag = new HashMap<>();
        for (SessionSignal signal : signals) {
            for (String tag : distinctTagsOf(signal.travelStyle())) {
                journeyCountByTag.merge(tag, 1, Integer::sum);
            }
        }
        List<String> repeated = new ArrayList<>();
        journeyCountByTag.forEach((tag, count) -> {
            if (count >= PROMOTION_MIN_COUNT) {
                repeated.add(tag);
            }
        });
        repeated.sort((left, right) -> {
            int byCount = Integer.compare(journeyCountByTag.get(right), journeyCountByTag.get(left));
            return byCount != 0 ? byCount : left.compareTo(right);
        });
        return repeated;
    }

    private static Set<String> distinctTagsOf(String travelStyleOrNull) {
        Set<String> tags = new HashSet<>();
        if (travelStyleOrNull == null) {
            return tags;
        }
        for (String piece : travelStyleOrNull.split(TAG_SEPARATOR)) {
            String tag = piece.strip();
            if (!tag.isEmpty()) {
                tags.add(tag);
            }
        }
        return tags;
    }

    /** 이동수단이 null 인 신호는 제외하고, 최댓값이 기준 이상이면서 유일할 때만 그 값을 돌려준다(아니면 null). */
    private static TransportType repeatedTransportOf(List<SessionSignal> signals) {
        Map<TransportType, Integer> countByTransport = new EnumMap<>(TransportType.class);
        for (SessionSignal signal : signals) {
            if (signal.transport() != null) {
                countByTransport.merge(signal.transport(), 1, Integer::sum);
            }
        }
        int max = countByTransport.values().stream().mapToInt(Integer::intValue).max().orElse(0);
        if (max < PROMOTION_MIN_COUNT) {
            return null;
        }
        List<TransportType> leaders = countByTransport.entrySet().stream()
                .filter(entry -> entry.getValue() == max).map(Map.Entry::getKey).toList();
        return leaders.size() == 1 ? leaders.get(0) : null;
    }
}
