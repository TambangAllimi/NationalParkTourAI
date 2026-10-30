package com.npjourney.pipeline.llm;

import com.npjourney.pipeline.dto.ExtractedConditionDto;
import java.util.Collections;
import java.util.EnumSet;
import java.util.Set;

/**
 * Step A 추출 대상 8필드(ExtractedConditionDto 컴포넌트 순서). jsonKey 는 프롬프트와 응답 JSON 의 키다.
 * 기입력 판단: enum 필드는 non-null, 문자열 필드는 non-blank(ConditionMergePolicy 와 같은 기준).
 */
enum ConditionField {

    REGION("region"),
    COMPANION("companion"),
    DURATION_TYPE("duration_type"),
    TRANSPORT("transport"),
    MAX_WALK_LEVEL("max_walk_level"),
    FOOD_PREF("food_pref"),
    TRAVEL_STYLE("travel_style"),
    REST_LEVEL("rest_level");

    private final String jsonKey;

    ConditionField(String jsonKey) {
        this.jsonKey = jsonKey;
    }

    String jsonKey() {
        return jsonKey;
    }

    /** 이 필드가 기입력 조건에 이미 채워져 있는지. */
    boolean isFilledIn(ExtractedConditionDto alreadyInput) {
        Object value = valueIn(alreadyInput);
        if (value instanceof String text) {
            return !text.isBlank();
        }
        return value != null;
    }

    /** 기입력이 아닌 필드의 불변 집합(선언 순서). null 이면 8필드 전부. */
    static Set<ConditionField> requestedFor(ExtractedConditionDto alreadyInputOrNull) {
        EnumSet<ConditionField> requested = EnumSet.allOf(ConditionField.class);
        if (alreadyInputOrNull != null) {
            requested.removeIf(field -> field.isFilledIn(alreadyInputOrNull));
        }
        return Collections.unmodifiableSet(requested);
    }

    private Object valueIn(ExtractedConditionDto dto) {
        return switch (this) {
            case REGION -> dto.region();
            case COMPANION -> dto.companion();
            case DURATION_TYPE -> dto.durationType();
            case TRANSPORT -> dto.transport();
            case MAX_WALK_LEVEL -> dto.maxWalkLevel();
            case FOOD_PREF -> dto.foodPref();
            case TRAVEL_STYLE -> dto.travelStyle();
            case REST_LEVEL -> dto.restLevel();
        };
    }
}
