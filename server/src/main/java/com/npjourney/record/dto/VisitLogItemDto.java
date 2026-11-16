package com.npjourney.record.dto;

import java.time.OffsetDateTime;
import java.util.List;

/** 방문한 장소 1곳. visitedAt = 매칭 사진의 가장 이른 촬영 시각, 없으면 계획 도착 시각(둘 다 없으면 null). */
public record VisitLogItemDto(OffsetDateTime visitedAt, String placeName, int photoCount, List<String> memos) {

    public VisitLogItemDto {
        memos = List.copyOf(memos);
    }
}
