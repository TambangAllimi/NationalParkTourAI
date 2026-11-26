package com.npjourney.record.entity;

import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.entity.BaseCreatedEntity;
import com.npjourney.common.enums.MatchStatus;
import com.npjourney.journey.entity.Journey;
import com.npjourney.journey.entity.JourneyItem;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.OffsetDateTime;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 여행 중 업로드한 사진과 EXIF 정보. 소유: record 패키지 담당(③). UNMATCHED 사진은 Step F 입력에서 제외한다. */
@Entity
@Table(name = "photo")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Photo extends BaseCreatedEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "photo_id")
    private Long photoId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "journey_id", nullable = false)
    private Journey journey;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "journey_item_id")
    private JourneyItem journeyItem;

    @Column(name = "file_url", nullable = false)
    private String fileUrl;

    @Column(name = "taken_at")
    private OffsetDateTime takenAt;

    @Embedded
    @AttributeOverrides({
            @AttributeOverride(name = "lat", column = @Column(name = "gps_lat")),
            @AttributeOverride(name = "lng", column = @Column(name = "gps_lng"))
    })
    private GeoPoint gps;

    @Column(name = "match_status", nullable = false)
    private MatchStatus matchStatus = MatchStatus.UNMATCHED;

    @Column(name = "memo")
    private String memo;

    public static Photo create(Journey journey, String fileUrl, OffsetDateTime takenAt, GeoPoint gps) {
        Photo photo = new Photo();
        photo.journey = journey;
        photo.fileUrl = fileUrl;
        photo.takenAt = takenAt;
        photo.gps = gps;
        return photo;
    }

    /** PHO-02: UNMATCHED 사진만 자동 매칭한다(MANUAL·AUTO 는 그대로). */
    public void matchAutomatically(JourneyItem item) {
        if (matchStatus != MatchStatus.UNMATCHED) {
            return;
        }
        this.journeyItem = item;
        this.matchStatus = MatchStatus.AUTO;
    }

    /** PHO-03: 사용자가 고른 항목에 연결한다. 이후 자동 매칭이 덮어쓰지 않는다. */
    public void matchManually(JourneyItem item) {
        this.journeyItem = item;
        this.matchStatus = MatchStatus.MANUAL;
    }

    /** PHO-04: 메모를 바꾸거나 null 로 지운다. 길이 검사는 요청 경계에서 한다. */
    public void changeMemo(String memo) {
        this.memo = memo;
    }
}
