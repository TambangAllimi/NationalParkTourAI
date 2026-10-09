package com.npjourney.session.policy;

import com.npjourney.pipeline.dto.ExtractedConditionDto;
import java.util.ArrayList;
import java.util.List;

/**
 * Step A 추출 결과를 현재 조건에 병합하는 순수 함수. 폼 값(현재 값)이 있으면 절대 덮어쓰지 않는다.
 * 영속성·Spring 에 의존하지 않는다(ADR-0030).
 */
public final class ConditionMergePolicy {

    private ConditionMergePolicy() {
    }

    /** current·extracted 가 null 이면 ExtractedConditionDto.empty() 로 본다. 입력을 바꾸지 않는다. */
    public static ConditionMergeResult merge(ExtractedConditionDto current, ExtractedConditionDto extracted) {
        ExtractedConditionDto now = current == null ? ExtractedConditionDto.empty() : current;
        ExtractedConditionDto found = extracted == null ? ExtractedConditionDto.empty() : extracted;
        List<ConditionConflict> conflicts = new ArrayList<>();

        // 충돌 목록이 컴포넌트 선언 순서가 되도록 이 순서로 평가한다.
        ExtractedConditionDto applied = new ExtractedConditionDto(
                mergeEnum("region", now.region(), found.region(), conflicts),
                mergeText("companion", now.companion(), found.companion(), conflicts),
                mergeEnum("durationType", now.durationType(), found.durationType(), conflicts),
                mergeEnum("transport", now.transport(), found.transport(), conflicts),
                mergeEnum("maxWalkLevel", now.maxWalkLevel(), found.maxWalkLevel(), conflicts),
                mergeText("foodPref", now.foodPref(), found.foodPref(), conflicts),
                mergeText("travelStyle", now.travelStyle(), found.travelStyle(), conflicts),
                mergeEnum("restLevel", now.restLevel(), found.restLevel(), conflicts));
        return new ConditionMergeResult(applied, conflicts);
    }

    /** 적용할 값을 돌려주고(없으면 null), 값이 다르면 충돌을 기록한다. */
    private static <T extends Enum<T>> T mergeEnum(String field, T current, T extracted,
                                                   List<ConditionConflict> conflicts) {
        if (extracted == null) {
            return null;
        }
        if (current == null) {
            return extracted;
        }
        if (!current.equals(extracted)) {
            conflicts.add(new ConditionConflict(field, current.name(), extracted.name()));
        }
        return null;
    }

    /** 문자열은 strip 한 값으로 비교·적용·기록하며 공백만 있으면 빈 값으로 본다. */
    private static String mergeText(String field, String current, String extracted,
                                    List<ConditionConflict> conflicts) {
        String foundText = stripToNull(extracted);
        if (foundText == null) {
            return null;
        }
        String currentText = stripToNull(current);
        if (currentText == null) {
            return foundText;
        }
        if (!currentText.equals(foundText)) {
            conflicts.add(new ConditionConflict(field, currentText, foundText));
        }
        return null;
    }

    private static String stripToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.strip();
    }
}
