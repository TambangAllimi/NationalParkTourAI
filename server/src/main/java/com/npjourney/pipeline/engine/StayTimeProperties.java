package com.npjourney.pipeline.engine;

import com.npjourney.common.enums.PlaceCategory;
import java.util.EnumMap;
import java.util.Map;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * 카테고리별 기본·최소 체류시간(분) 설정(app.engine.stay-time.*).
 * 코드 기본값과 키 단위로 병합해 6개 카테고리를 모두 가진 불변 맵을 만들고, 잘못된 값이면 기동을 거부한다.
 */
@ConfigurationProperties("app.engine.stay-time")
public record StayTimeProperties(
        Map<PlaceCategory, Integer> defaultMinutes,
        Map<PlaceCategory, Integer> minimumMinutes) {

    private static final String DEFAULT_KEY = "app.engine.stay-time.default-minutes.";
    private static final String MINIMUM_KEY = "app.engine.stay-time.minimum-minutes.";

    public StayTimeProperties {
        defaultMinutes = mergeWithCodeDefaults(defaultMinutes, codeDefaultMinutes(), DEFAULT_KEY);
        minimumMinutes = mergeWithCodeDefaults(minimumMinutes, codeMinimumMinutes(), MINIMUM_KEY);
        requireMinimumNotAboveDefault(defaultMinutes, minimumMinutes);
    }

    /** 설정이 없을 때와 같은 코드 기본값 인스턴스. */
    public static StayTimeProperties defaults() {
        return new StayTimeProperties(null, null);
    }

    private static Map<PlaceCategory, Integer> codeDefaultMinutes() {
        Map<PlaceCategory, Integer> minutes = new EnumMap<>(PlaceCategory.class);
        minutes.put(PlaceCategory.TRAIL, 120);
        minutes.put(PlaceCategory.FOOD, 60);
        minutes.put(PlaceCategory.SIGHTSEEING, 60);
        minutes.put(PlaceCategory.EXPERIENCE, 90);
        minutes.put(PlaceCategory.COMMERCIAL, 40);
        minutes.put(PlaceCategory.LODGING, 0);
        return minutes;
    }

    private static Map<PlaceCategory, Integer> codeMinimumMinutes() {
        Map<PlaceCategory, Integer> minutes = new EnumMap<>(PlaceCategory.class);
        minutes.put(PlaceCategory.TRAIL, 60);
        minutes.put(PlaceCategory.FOOD, 30);
        minutes.put(PlaceCategory.SIGHTSEEING, 30);
        minutes.put(PlaceCategory.EXPERIENCE, 60);
        minutes.put(PlaceCategory.COMMERCIAL, 20);
        minutes.put(PlaceCategory.LODGING, 0);
        return minutes;
    }

    private static Map<PlaceCategory, Integer> mergeWithCodeDefaults(
            Map<PlaceCategory, Integer> overrides, Map<PlaceCategory, Integer> codeDefaults, String keyPrefix) {
        Map<PlaceCategory, Integer> merged = new EnumMap<>(codeDefaults);
        if (overrides != null) {
            for (PlaceCategory category : PlaceCategory.values()) {
                if (overrides.containsKey(category)) {
                    merged.put(category, overrides.get(category));
                }
            }
        }
        for (PlaceCategory category : PlaceCategory.values()) {
            Integer value = merged.get(category);
            if (value == null || value < 0) {
                throw new IllegalArgumentException(
                        keyPrefix + category.name() + " 은 0 이상이어야 합니다(현재 " + value + ").");
            }
        }
        return Map.copyOf(merged);
    }

    private static void requireMinimumNotAboveDefault(
            Map<PlaceCategory, Integer> defaults, Map<PlaceCategory, Integer> minimums) {
        for (PlaceCategory category : PlaceCategory.values()) {
            int defaultValue = defaults.get(category);
            int minimumValue = minimums.get(category);
            if (minimumValue > defaultValue) {
                throw new IllegalArgumentException(MINIMUM_KEY + category.name() + "(" + minimumValue
                        + ") 은 " + DEFAULT_KEY + category.name() + "(" + defaultValue + ") 이하여야 합니다.");
            }
        }
    }
}
