package com.npjourney.record.service;

import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.journey.entity.JourneyItem;
import com.npjourney.record.config.PhotoMatchProperties;
import com.npjourney.record.entity.Photo;
import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Collections;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * 자동 매칭 규칙(PHO-02). 촬영시간이 항목의 도착~출발(± 여유) 안이고 GPS 가 임계 거리 안이면 매칭한다.
 * 순수 계산이다: 입력을 바꾸지 않고 photoId → 항목 결과만 돌려준다.
 */
public final class PhotoMatcher {

    private static final double EARTH_RADIUS_METERS = 6_371_000.0;

    private final PhotoMatchProperties properties;

    public PhotoMatcher(PhotoMatchProperties properties) {
        this.properties = properties;
    }

    /** 촬영시간·GPS 가 모두 있는 사진만 본다. 후보가 여럿이면 가장 가까운 항목, 같으면 seqNo 가 작은 항목. */
    public Map<Long, JourneyItem> match(List<Photo> unmatched, List<JourneyItem> items) {
        Map<Long, JourneyItem> result = new LinkedHashMap<>();
        for (Photo photo : unmatched) {
            if (photo.getTakenAt() == null || photo.getGps() == null) {
                continue;
            }
            bestItemFor(photo, items).ifPresent(item -> result.put(photo.getPhotoId(), item));
        }
        return Collections.unmodifiableMap(result);
    }

    private Optional<JourneyItem> bestItemFor(Photo photo, List<JourneyItem> items) {
        Comparator<JourneyItem> nearestFirst = Comparator
                .comparingDouble((JourneyItem item) -> distanceMeters(photo.getGps(), item.getPoint()))
                .thenComparingInt(JourneyItem::getSeqNo);
        return items.stream()
                .filter(item -> isTimeCandidate(item, photo.getTakenAt()))
                .filter(item -> distanceMeters(photo.getGps(), item.getPoint()) <= thresholdMeters(item))
                .min(nearestFirst);
    }

    private boolean isTimeCandidate(JourneyItem item, OffsetDateTime takenAt) {
        if (item.getArrivalTime() == null || item.getDepartureTime() == null || item.getPoint() == null) {
            return false;
        }
        Duration slack = Duration.ofMinutes(properties.timeSlackMinutes());
        return !takenAt.isBefore(item.getArrivalTime().minus(slack))
                && !takenAt.isAfter(item.getDepartureTime().plus(slack));
    }

    private double thresholdMeters(JourneyItem item) {
        return item.getCategory() == PlaceCategory.TRAIL
                ? properties.trailDistanceMeters()
                : properties.distanceMeters();
    }

    /** Haversine 거리(m). */
    private static double distanceMeters(GeoPoint from, GeoPoint to) {
        double lat1 = Math.toRadians(from.getLat());
        double lat2 = Math.toRadians(to.getLat());
        double deltaLat = lat2 - lat1;
        double deltaLng = Math.toRadians(to.getLng() - from.getLng());
        double a = Math.pow(Math.sin(deltaLat / 2), 2)
                + Math.cos(lat1) * Math.cos(lat2) * Math.pow(Math.sin(deltaLng / 2), 2);
        return 2 * EARTH_RADIUS_METERS * Math.asin(Math.sqrt(a));
    }
}
