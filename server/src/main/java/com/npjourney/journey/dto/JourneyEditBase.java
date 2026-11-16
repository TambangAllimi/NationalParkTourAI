package com.npjourney.journey.dto;

import java.util.Objects;
import java.util.stream.Collectors;

/**
 * 편집 계산의 입력이 되는 읽기 단계 결과(내부용). sessionId 는 세션이 없으면 null 이다.
 * fingerprint 는 쓰기 단계가 로드 시점과 같은 일정인지 확인하는 값이다.
 */
public record JourneyEditBase(JourneyResponseDto journey, String sessionId) {

    private static final String ITEM_SEPARATOR = ",";

    public JourneyEditBase {
        Objects.requireNonNull(journey, "journey");
    }

    /** 로드 시점의 {@code itemId:seqNo:placeType:placeRefId:completed} 목록 문자열. */
    public String fingerprint() {
        return journey.items().stream()
                .map(item -> item.itemId() + ":" + item.seqNo() + ":" + item.placeType() + ":"
                        + item.placeRefId() + ":" + item.completed())
                .collect(Collectors.joining(ITEM_SEPARATOR));
    }
}
