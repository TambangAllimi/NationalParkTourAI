package com.npjourney.common.embeddable;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 위경도 값 객체. 출발지·사진 GPS 처럼 컬럼명이 다른 곳은 @AttributeOverride 로 지정한다. */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class GeoPoint {

    @Column(name = "lat")
    private Double lat;

    @Column(name = "lng")
    private Double lng;

    public GeoPoint(Double lat, Double lng) {
        this.lat = lat;
        this.lng = lng;
    }
}
