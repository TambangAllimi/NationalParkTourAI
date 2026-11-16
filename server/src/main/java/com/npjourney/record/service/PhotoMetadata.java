package com.npjourney.record.service;

import com.npjourney.common.embeddable.GeoPoint;
import java.time.OffsetDateTime;

/** 원본 사진에서 읽은 촬영시간·GPS. 없으면 null. */
public record PhotoMetadata(OffsetDateTime takenAt, GeoPoint gps) {

    public static PhotoMetadata empty() {
        return new PhotoMetadata(null, null);
    }
}
