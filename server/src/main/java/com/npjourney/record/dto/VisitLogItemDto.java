package com.npjourney.record.dto;

import java.time.OffsetDateTime;
import java.util.List;

/**
 * 방문한 장소 1곳. visitedAt = 매칭 사진의 가장 이른 촬영 시각, 없으면 계획 도착 시각(둘 다 없으면 null).
 * foodPlace = 일정 항목 카테고리가 FOOD(식당·카페)인지. 여행기에서 먹거나 마신 일을 쓸 수 있는 장소인지 알려 준다.
 */
public record VisitLogItemDto(OffsetDateTime visitedAt, String placeName, int photoCount, List<String> memos,
        boolean foodPlace) {

    public VisitLogItemDto {
        memos = List.copyOf(memos);
    }

    /** 식당·카페가 아닌 장소. */
    public VisitLogItemDto(OffsetDateTime visitedAt, String placeName, int photoCount, List<String> memos) {
        this(visitedAt, placeName, photoCount, memos, false);
    }
}
