package com.npjourney.pipeline.search;

import java.util.List;
import java.util.Map;
import java.util.Optional;

/** 세션 동반자와 POI suitable_for 의 적합 판정. 동반자 어휘(별칭)는 이 클래스에만 둔다. */
final class CompanionMatcher {

    /** 세션 동반자 어휘 → suitable_for 어휘. AT-05 확정 시 이 상수만 바꾼다. */
    static final Map<String, String> COMPANION_ALIASES = Map.of(
            "부모님", "고령자",
            "유아가족", "유아");

    /** 세션 동반자 어휘 → POI tags 의 동반자 라벨(V14). 여기 없는 동반자는 같은 단어를 그대로 쓴다. */
    static final Map<String, String> COMPANION_LABELS = Map.of("혼자", "개인");

    private CompanionMatcher() {
    }

    /** 태그 가산에 쓸 동반자 라벨. 라벨이 없는 장소를 빼지 않으므로 필터인 {@link #matches} 와 별개다. */
    static Optional<String> labelOf(String companion) {
        if (companion == null || companion.isBlank()) {
            return Optional.empty();
        }
        String wanted = companion.strip();
        return Optional.of(COMPANION_LABELS.getOrDefault(wanted, wanted));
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
