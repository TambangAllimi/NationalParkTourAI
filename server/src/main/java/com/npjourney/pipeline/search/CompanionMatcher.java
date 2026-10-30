package com.npjourney.pipeline.search;

import java.util.List;
import java.util.Map;

/** 세션 동반자와 POI suitable_for 의 적합 판정. 동반자 어휘(별칭)는 이 클래스에만 둔다. */
final class CompanionMatcher {

    /** 세션 동반자 어휘 → suitable_for 어휘. AT-05 확정 시 이 상수만 바꾼다. */
    static final Map<String, String> COMPANION_ALIASES = Map.of(
            "부모님", "고령자",
            "유아가족", "유아");

    private CompanionMatcher() {
    }

    static boolean matches(String companion, String suitableFor) {
        if (companion == null || companion.isBlank() || suitableFor == null || suitableFor.isBlank()) {
            return true;
        }
        String wanted = companion.strip();
        List<String> suitable = TagTokens.split(suitableFor);
        String alias = COMPANION_ALIASES.get(wanted);
        return suitable.contains(wanted) || (alias != null && suitable.contains(alias));
    }
}
