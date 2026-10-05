package com.npjourney.place.entity;

import com.npjourney.common.embeddable.ExternalRef;
import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.embeddable.SourceInfo;
import com.npjourney.common.enums.Difficulty;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.RegionName;
import com.npjourney.common.enums.SlopeType;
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

/**
 * 국립공원 탐방코스 원본 데이터(Retrieval 대상). 소유: place 패키지 담당(④).
 * search_vector(tsvector 생성 컬럼)는 매핑하지 않고 네이티브 쿼리로만 사용한다.
 */
@Entity
@Table(name = "national_park_course")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class NationalParkCourse {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "course_id")
    private Long courseId;

    @Column(name = "park_name", nullable = false)
    private ParkName parkName;

    @Column(name = "region", nullable = false)
    private RegionName region;

    @Column(name = "course_name", nullable = false)
    private String courseName;

    @Column(name = "difficulty", nullable = false)
    private Difficulty difficulty;

    @Column(name = "distance_km")
    private Float distanceKm;

    @Column(name = "duration_min")
    private Integer durationMin;

    @Column(name = "slope_type")
    private SlopeType slopeType;

    @Embedded
    private GeoPoint point;

    @Column(name = "facilities")
    private String facilities;

    @Column(name = "restrictions")
    private String restrictions;

    @Column(name = "operating_hours")
    private String operatingHours;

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

    public static NationalParkCourse create(ParkName parkName, RegionName region, String courseName,
                                            Difficulty difficulty, GeoPoint point, SourceInfo sourceInfo) {
        NationalParkCourse course = new NationalParkCourse();
        course.parkName = parkName;
        course.region = region;
        course.courseName = courseName;
        course.difficulty = difficulty;
        course.point = point;
        course.externalRef = new ExternalRef(null, null);
        course.sourceInfo = sourceInfo;
        return course;
    }
}
