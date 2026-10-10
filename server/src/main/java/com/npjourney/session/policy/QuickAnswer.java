package com.npjourney.session.policy;

import com.npjourney.common.enums.RestLevel;
import java.util.Arrays;
import java.util.Optional;

/**
 * D-4 빠른 답변 칩. 요청 코드는 상수 이름이며 칩의 의미(효과 값)는 이 enum 한 곳에만 둔다(Handoff 7.6, 가정).
 * 효과 없음(SKIP_TODAY)은 세 값이 모두 null 이다.
 */
public enum QuickAnswer {

    PHOTO_FOCUS("사진 위주", null, null),
    QUIET_SCENERY("경치는 한적", null, null),
    REST_OFTEN(null, RestLevel.OFTEN, null),
    LUNCH_KOREAN(null, null, "한식"),
    SKIP_TODAY(null, null, null);

    private final String travelStyleTag;
    private final RestLevel restLevel;
    private final String foodPref;

    QuickAnswer(String travelStyleTag, RestLevel restLevel, String foodPref) {
        this.travelStyleTag = travelStyleTag;
        this.restLevel = restLevel;
        this.foodPref = foodPref;
    }

    /** 정확 일치·대소문자 구분·strip 안 함. null·공백·미지정 코드는 empty. */
    public static Optional<QuickAnswer> fromCode(String code) {
        return Arrays.stream(values())
                .filter(quickAnswer -> quickAnswer.name().equals(code))
                .findFirst();
    }

    /** travelStyle 에 중복 없이 덧붙일 태그. */
    public Optional<String> travelStyleTag() {
        return Optional.ofNullable(travelStyleTag);
    }

    /** 설정(덮어쓰기)할 휴식 빈도. */
    public Optional<RestLevel> restLevel() {
        return Optional.ofNullable(restLevel);
    }

    /** 현재 값이 비어 있을 때만 채울 음식 선호. */
    public Optional<String> foodPref() {
        return Optional.ofNullable(foodPref);
    }
}
