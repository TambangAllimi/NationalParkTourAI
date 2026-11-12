package com.npjourney.record.config;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 자동 매칭 임계값. 탐방 코스는 좌표가 입구 한 점이라 거리 임계값을 넓게 둔다. */
@ConfigurationProperties("app.photo.match")
public record PhotoMatchProperties(Integer timeSlackMinutes, Integer distanceMeters, Integer trailDistanceMeters) {

    static final int DEFAULT_TIME_SLACK_MINUTES = 30;
    static final int DEFAULT_DISTANCE_METERS = 500;
    static final int DEFAULT_TRAIL_DISTANCE_METERS = 3000;

    public PhotoMatchProperties {
        timeSlackMinutes = timeSlackMinutes == null ? DEFAULT_TIME_SLACK_MINUTES : timeSlackMinutes;
        distanceMeters = distanceMeters == null ? DEFAULT_DISTANCE_METERS : distanceMeters;
        trailDistanceMeters = trailDistanceMeters == null ? DEFAULT_TRAIL_DISTANCE_METERS : trailDistanceMeters;
    }

    public static PhotoMatchProperties defaults() {
        return new PhotoMatchProperties(null, null, null);
    }
}
