package com.npjourney.record.dto;

import com.npjourney.common.enums.MatchStatus;
import com.npjourney.record.entity.Photo;
import java.time.OffsetDateTime;
import java.util.UUID;

/** PHO-01~04 공통 응답. 좌표 값은 싣지 않고 원본에 GPS 가 있었는지만 알린다. */
public record PhotoResponseDto(
        Long photoId,
        UUID journeyId,
        Long journeyItemId,
        String fileUrl,
        OffsetDateTime takenAt,
        boolean gpsAvailable,
        MatchStatus matchStatus,
        String memo,
        OffsetDateTime createdAt) {

    public static PhotoResponseDto from(Photo photo) {
        throw new UnsupportedOperationException("S4 에서 구현");
    }
}
