package com.npjourney.journey.entity;

import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.embeddable.PlaceRef;
import com.npjourney.common.embeddable.SourceInfo;
import com.npjourney.common.entity.BaseTimeEntity;
import com.npjourney.common.enums.AddedVia;
import com.npjourney.common.enums.PlaceCategory;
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
import org.hibernate.annotations.DynamicUpdate;

/**
 * 일정표의 한 줄. 코스와 지역 콘텐츠를 다형 참조로 담고 장소명·좌표·출처는 생성 시점에 복사한 스냅샷이다.
 * (journey_id, seq_no) UNIQUE 는 DEFERRABLE 이라 한 트랜잭션 안에서 순서를 교환할 수 있다.
 */
@Entity
@Table(name = "journey_item")
@DynamicUpdate
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class JourneyItem extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "item_id")
    private Long itemId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "journey_id", nullable = false)
    private Journey journey;

    @Column(name = "seq_no", nullable = false)
    private int seqNo;

    @Embedded
    private PlaceRef placeRef;

    @Column(name = "place_name", nullable = false)
    private String placeName;

    @Embedded
    private GeoPoint point;

    @Column(name = "category", nullable = false)
    private PlaceCategory category;

    @Column(name = "arrival_time")
    private OffsetDateTime arrivalTime;

    @Column(name = "departure_time")
    private OffsetDateTime departureTime;

    @Column(name = "duration_min")
    private Integer durationMin;

    @Column(name = "travel_time_to_next_min")
    private Integer travelTimeToNextMin;

    @Column(name = "travel_estimated", nullable = false)
    private boolean travelEstimated;

    @Column(name = "is_completed", nullable = false)
    private boolean completed;

    @Column(name = "recommend_reason")
    private String recommendReason;

    @Embedded
    private SourceInfo sourceInfo;

    @Column(name = "added_via", nullable = false)
    private AddedVia addedVia = AddedVia.INITIAL;

    private JourneyItem(int seqNo, PlaceRef placeRef, String placeName, GeoPoint point,
                        PlaceCategory category, SourceInfo sourceInfo, AddedVia addedVia) {
        this.seqNo = seqNo;
        this.placeRef = placeRef;
        this.placeName = placeName;
        this.point = point;
        this.category = category;
        this.sourceInfo = sourceInfo;
        this.addedVia = addedVia;
    }

    public static JourneyItem create(int seqNo, PlaceRef placeRef, String placeName, GeoPoint point,
                                     PlaceCategory category, SourceInfo sourceInfo, AddedVia addedVia) {
        return new JourneyItem(seqNo, placeRef, placeName, point, category, sourceInfo, addedVia);
    }

    void attachTo(Journey journey) {
        this.journey = journey;
    }

    /** 도착·출발 시각, 체류 분, 다음 장소까지 이동 정보를 기록한다. */
    public void schedule(OffsetDateTime arrivalTime, OffsetDateTime departureTime, Integer durationMin,
                         Integer travelTimeToNextMin, boolean travelEstimated) {
        this.arrivalTime = arrivalTime;
        this.departureTime = departureTime;
        this.durationMin = durationMin;
        this.travelTimeToNextMin = travelTimeToNextMin;
        this.travelEstimated = travelEstimated;
    }

    /** 순번만 바꾼다. 시각·이동 값은 {@link #schedule} 로 따로 기록한다. */
    public void moveTo(int seqNo) {
        throw new UnsupportedOperationException("edit: S4 에서 구현");
    }

    public void markCompleted() {
        this.completed = true;
    }

    public void unmarkCompleted() {
        this.completed = false;
    }

    public void updateReason(String recommendReason) {
        this.recommendReason = recommendReason;
    }
}
