package com.npjourney.pipeline.search;

import java.util.Collections;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;

/** 콤마 구분 자유 텍스트(tags·suitable_for·취향)를 토큰으로 나눈다. */
final class TagTokens {

    private static final String TOKEN_DELIMITER = ",";

    private TagTokens() {
    }

    /** 콤마로 나눠 strip 하고 빈 토큰·중복을 뺀다(첫 등장 순서 유지). 정규식 없이 선형 시간이다. */
    static List<String> split(String raw) {
        if (raw == null || raw.isBlank()) {
            return List.of();
        }
        Set<String> tokens = new LinkedHashSet<>();
        for (String token : raw.split(TOKEN_DELIMITER)) {
            String stripped = token.strip();
            if (!stripped.isEmpty()) {
                tokens.add(stripped);
            }
        }
        return List.copyOf(tokens);
    }

    /** foodPref 다음 travelStyle 토큰을 순서대로 담은 불변 집합. */
    static Set<String> preferenceTokens(String foodPref, String travelStyle) {
        Set<String> tokens = new LinkedHashSet<>(split(foodPref));
        tokens.addAll(split(travelStyle));
        return Collections.unmodifiableSet(tokens);
    }
}
