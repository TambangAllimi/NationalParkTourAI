package com.npjourney.user.policy;

import com.npjourney.common.enums.TransportType;
import java.util.List;

/** 프로필로 승격할 값. travelStyleTags 가 비고 mobilityPref 가 null 이면 승격할 것이 없다. */
public record ProfilePromotion(List<String> travelStyleTags, TransportType mobilityPref) {

    public ProfilePromotion {
        travelStyleTags = travelStyleTags == null ? List.of() : List.copyOf(travelStyleTags);
    }

    public static ProfilePromotion none() {
        return new ProfilePromotion(List.of(), null);
    }

    public boolean isEmpty() {
        return travelStyleTags.isEmpty() && mobilityPref == null;
    }
}
