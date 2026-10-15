package com.npjourney.journey.entity;

import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.entity.BaseTimeEntity;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.session.entity.SessionCondition;
import com.npjourney.user.entity.AppUser;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.CascadeType;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.OneToMany;
import jakarta.persistence.OrderBy;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.UUID;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.DynamicUpdate;

/**
 * 확정된 여행 일정의 헤더. URL 에 노출되므로 UUID 를 쓰고 items 의 생명주기를 소유한다.
 * 출발·귀가 구간은 journey_item 이 아니라 이 헤더에 둔다.
 * 재계획·편집 등 나머지 도메인 메서드는 journey 슬라이스가 추가한다.
 */
@Entity
@Table(name = "journey")
@DynamicUpdate
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class Journey extends BaseTimeEntity {

    @Id
    @GeneratedValue(strategy = GenerationType.UUID)
    @Column(name = "journey_id")
    private UUID journeyId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private AppUser user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "session_id")
    private SessionCondition session;

    @Column(name = "region", nullable = false)
    private ParkName region;

    @Column(name = "title")
    private String title;

    @Column(name = "status", nullable = false)
    private JourneyStatus status = JourneyStatus.PLANNING;

    @Column(name = "duration_type")
    private DurationType durationType;

    @Column(name = "transport")
    private TransportType transport;

    @Column(name = "start_date")
    private LocalDate startDate;

    @Column(name = "origin_name")
    private String originName;

    @Embedded
    @AttributeOverrides({
            @AttributeOverride(name = "lat", column = @Column(name = "origin_lat")),
            @AttributeOverride(name = "lng", column = @Column(name = "origin_lng"))
    })
    private GeoPoint origin;

    @Column(name = "departure_time")
    private OffsetDateTime departureTime;

    @Column(name = "origin_travel_min")
    private Integer originTravelMin;

    @Column(name = "origin_travel_estimated", nullable = false)
    private boolean originTravelEstimated;

    @Column(name = "return_travel_min")
    private Integer returnTravelMin;

    @Column(name = "return_travel_estimated", nullable = false)
    private boolean returnTravelEstimated;

    @Column(name = "memo")
    private String memo;

    @Column(name = "reason_status", nullable = false)
    private ReasonStatus reasonStatus = ReasonStatus.DONE;

    @OneToMany(mappedBy = "journey", cascade = CascadeType.ALL, orphanRemoval = true)
    @OrderBy("seqNo")
    private List<JourneyItem> items = new ArrayList<>();

    private Journey(AppUser user, SessionCondition session, ParkName region, String title,
                    DurationType durationType, TransportType transport, LocalDate startDate) {
        this.user = user;
        this.session = session;
        this.region = region;
        this.title = title;
        this.durationType = durationType;
        this.transport = transport;
        this.startDate = startDate;
    }

    public static Journey create(AppUser user, SessionCondition session, ParkName region, String title,
                                 DurationType durationType, TransportType transport, LocalDate startDate) {
        return new Journey(user, session, region, title, durationType, transport, startDate);
    }

    public void addItem(JourneyItem item) {
        item.attachTo(this);
        this.items.add(item);
    }

    /** 출발지와 출발·귀가 이동 정보를 헤더에 기록한다. */
    public void recordDeparture(String originName, GeoPoint origin, OffsetDateTime departureTime,
                                Integer originTravelMin, boolean originTravelEstimated,
                                Integer returnTravelMin, boolean returnTravelEstimated) {
        this.originName = originName;
        this.origin = origin;
        this.departureTime = departureTime;
        this.originTravelMin = originTravelMin;
        this.originTravelEstimated = originTravelEstimated;
        this.returnTravelMin = returnTravelMin;
        this.returnTravelEstimated = returnTravelEstimated;
    }

    /** 소유 사용자와 세션 참조를 한 번만 연결한다(둘 다 non-null, 이미 연결돼 있으면 예외). */
    public void assignOwner(AppUser user, SessionCondition session) {
        Objects.requireNonNull(user, "user");
        Objects.requireNonNull(session, "session");
        if (this.user != null || this.session != null) {
            throw new IllegalStateException("이미 소유자가 연결된 Journey 입니다.");
        }
        this.user = user;
        this.session = session;
    }

    /** 계획중 → 진행중 → 종료 순서만 허용한다. */
    public void changeStatus(JourneyStatus next) {
        if (!status.canChangeTo(next)) {
            throw new BusinessException(ErrorCode.INVALID_STATUS_TRANSITION);
        }
        this.status = next;
    }

    public void rename(String title) {
        this.title = title;
    }

    public void updateMemo(String memo) {
        this.memo = memo;
    }

    public void markReasonStatus(ReasonStatus reasonStatus) {
        this.reasonStatus = reasonStatus;
    }

    /** itemId 로 항목을 찾는다. 이 Journey 의 항목이 아니면 empty. */
    public Optional<JourneyItem> findItem(Long itemId) {
        if (itemId == null) {
            return Optional.empty();
        }
        return items.stream().filter(item -> itemId.equals(item.getItemId())).findFirst();
    }

    /** itemId 의 항목을 목록에서 뺀다(orphanRemoval 로 삭제). 없으면 JOURNEY_ITEM_NOT_FOUND. */
    public void removeItem(Long itemId) {
        JourneyItem target = findItem(itemId)
                .orElseThrow(() -> new BusinessException(ErrorCode.JOURNEY_ITEM_NOT_FOUND));
        this.items.removeIf(item -> item == target);
    }

    /** 추천 이유 생성을 다시 시작하는 상태(PENDING)로 되돌린다. */
    public void restartReasonGeneration() {
        this.reasonStatus = ReasonStatus.PENDING;
    }
}
