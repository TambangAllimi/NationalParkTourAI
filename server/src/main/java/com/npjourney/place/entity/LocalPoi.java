package com.npjourney.place.entity;

import com.npjourney.common.embeddable.ExternalRef;
import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.embeddable.SourceInfo;
import com.npjourney.common.enums.PoiCategory;
import com.npjourney.common.enums.RegionName;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.UpdateTimestamp;

/** 정읍·무주 지역 콘텐츠(식음·관광·체험·숙박·상권). 소유: place 패키지 담당(④). */
@Entity
@Table(name = "local_poi")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class LocalPoi {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "poi_id")
    private Long poiId;

    @Column(name = "region", nullable = false)
    private RegionName region;

    @Column(name = "category", nullable = false)
    private PoiCategory category;

    @Column(name = "name", nullable = false)
    private String name;

    @Column(name = "address")
    private String address;

    @Column(name = "tags")
    private String tags;

    @Embedded
    private GeoPoint point;

    @Column(name = "business_hours")
    private String businessHours;

    @Column(name = "price_level")
    private Short priceLevel;

    @Column(name = "suitable_for")
    private String suitableFor;

    @Column(name = "image_url")
    private String imageUrl;

    @Column(name = "description")
    private String description;

    @Embedded
    private ExternalRef externalRef;

    @Embedded
    private SourceInfo sourceInfo;

    @UpdateTimestamp
    @Column(name = "updated_at", nullable = false)
    private OffsetDateTime updatedAt;

    public static LocalPoi create(RegionName region, PoiCategory category, String name,
                                  GeoPoint point, SourceInfo sourceInfo) {
        LocalPoi poi = new LocalPoi();
        poi.region = region;
        poi.category = category;
        poi.name = name;
        poi.point = point;
        poi.externalRef = new ExternalRef(null, null);
        poi.sourceInfo = sourceInfo;
        return poi;
    }
}
