package com.npjourney.session.entity;

import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.entity.BaseCreatedEntity;
import com.npjourney.common.enums.DurationType;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.RestLevel;
import com.npjourney.common.enums.TransportType;
import com.npjourney.common.enums.WalkLevel;
import com.npjourney.pipeline.dto.ExtractedConditionDto;
import com.npjourney.session.dto.SessionConditionRequestDto;
import com.npjourney.session.policy.QuickAnswer;
import com.npjourney.theme.entity.ThemeCard;
import com.npjourney.user.entity.AppUser;
import jakarta.persistence.AttributeOverride;
import jakarta.persistence.AttributeOverrides;
import jakarta.persistence.Column;
import jakarta.persistence.Embedded;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import java.time.LocalDate;
import java.time.LocalTime;
import java.util.Arrays;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.JdbcType;
import org.hibernate.type.descriptor.jdbc.LocalTimeJdbcType;

/**
 * 이번 여행에서만 적용되는 조건(F01). 게스트 진입 단계를 고려해 대부분 NULL 을 허용한다.
 * v6: 예산·숙박 입력 컬럼은 없다. 폼 반영·병합 메서드는 session 슬라이스가 추가한다.
 */
@Entity
@Table(name = "session_condition")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class SessionCondition extends BaseCreatedEntity {

    private static final String TAG_DELIMITER = ",";

    @Id
    @Column(name = "session_id")
    private String sessionId;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private AppUser user;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "theme_id")
    private ThemeCard theme;

    @Column(name = "region")
    private ParkName region;

    @Column(name = "purpose")
    private String purpose;

    @Column(name = "companion")
    private String companion;

    @Column(name = "food_pref")
    private String foodPref;

    @Column(name = "date")
    private LocalDate date;

    @Column(name = "duration_type")
    private DurationType durationType;

    @Column(name = "departure_point")
    private String departurePoint;

    @Embedded
    @AttributeOverrides({
            @AttributeOverride(name = "lat", column = @Column(name = "departure_lat")),
            @AttributeOverride(name = "lng", column = @Column(name = "departure_lng"))
    })
    private GeoPoint departure;

    @Column(name = "available_time_start")
    @JdbcType(LocalTimeJdbcType.class)
    private LocalTime availableTimeStart;

    @Column(name = "available_time_end")
    @JdbcType(LocalTimeJdbcType.class)
    private LocalTime availableTimeEnd;

    @Column(name = "transport")
    private TransportType transport;

    @Column(name = "max_walk_level")
    private WalkLevel maxWalkLevel;

    @Column(name = "travel_style")
    private String travelStyle;

    @Column(name = "rest_level")
    private RestLevel restLevel;

    @Column(name = "refine_text")
    private String refineText;

    private SessionCondition(String sessionId, AppUser user) {
        this.sessionId = sessionId;
        this.user = user;
    }

    public static SessionCondition create(String sessionId, AppUser user) {
        return new SessionCondition(sessionId, user);
    }

    /**
     * 폼 값(themeId 제외 13필드)을 null 포함 그대로 덮어쓰고 theme 연관을 인자로 정한다.
     * theme 은 form.themeId() 로 조회한 엔티티이거나 null 이다(서비스가 보장). 보완 값은 건드리지 않는다.
     */
    public void applyForm(SessionConditionRequestDto form, ThemeCard theme) {
        this.theme = theme;
        this.region = form.region();
        this.purpose = form.purpose();
        this.companion = form.companion();
        this.foodPref = form.foodPref();
        this.date = form.date();
        this.durationType = form.durationType();
        this.departurePoint = form.departurePoint();
        this.departure = toDeparture(form.departureLat(), form.departureLng());
        this.availableTimeStart = form.availableTimeStart();
        this.availableTimeEnd = form.availableTimeEnd();
        this.transport = form.transport();
        this.maxWalkLevel = form.maxWalkLevel();
    }

    /**
     * 칩을 목록 순서대로 적용한다. travelStyle 태그는 중복 없이 덧붙이고, restLevel 은 설정(덮어씀),
     * foodPref 는 현재 값이 비어 있을 때만 채운다. 그 밖의 필드는 건드리지 않는다.
     */
    public void applyQuickAnswers(List<QuickAnswer> quickAnswers) {
        for (QuickAnswer quickAnswer : quickAnswers) {
            quickAnswer.travelStyleTag().ifPresent(this::addTravelStyleTag);
            quickAnswer.restLevel().ifPresent(level -> this.restLevel = level);
            quickAnswer.foodPref().ifPresent(food -> this.foodPref = fillIfBlank(this.foodPref, food));
        }
    }

    /** Step A 8필드 중 applied 가 non-null 이고 엔티티 현재 값이 비어 있는 항목만 채운다(폼 값 이중 방어). */
    public void applyExtracted(ExtractedConditionDto applied) {
        this.region = fillIfNull(this.region, applied.region());
        this.companion = fillIfBlank(this.companion, applied.companion());
        this.durationType = fillIfNull(this.durationType, applied.durationType());
        this.transport = fillIfNull(this.transport, applied.transport());
        this.maxWalkLevel = fillIfNull(this.maxWalkLevel, applied.maxWalkLevel());
        this.foodPref = fillIfBlank(this.foodPref, applied.foodPref());
        this.travelStyle = fillIfBlank(this.travelStyle, applied.travelStyle());
        this.restLevel = fillIfNull(this.restLevel, applied.restLevel());
    }

    /** userText 가 null·공백이 아니면 refineText 를 원문으로 덮어쓴다. 아니면 변화 없음. */
    public void applyRefineText(String userText) {
        if (userText == null || userText.isBlank()) {
            return;
        }
        this.refineText = userText;
    }

    /** Step A 8필드를 null 포함 그대로 내보낸다. */
    public ExtractedConditionDto toExtractedCondition() {
        return new ExtractedConditionDto(region, companion, durationType, transport, maxWalkLevel, foodPref,
                travelStyle, restLevel);
    }

    /** 콤마 구분 태그 목록에 없을 때만 뒤에 덧붙인다. 태그는 strip 한 값의 정확 일치로 비교한다. */
    private void addTravelStyleTag(String tag) {
        if (isBlank(travelStyle)) {
            this.travelStyle = tag;
            return;
        }
        boolean alreadyTagged = Arrays.stream(travelStyle.split(TAG_DELIMITER))
                .map(String::strip)
                .anyMatch(tag::equals);
        if (!alreadyTagged) {
            this.travelStyle = travelStyle + TAG_DELIMITER + tag;
        }
    }

    private static <T> T fillIfNull(T current, T candidate) {
        return current == null ? candidate : current;
    }

    private static String fillIfBlank(String current, String candidate) {
        return isBlank(current) && candidate != null ? candidate : current;
    }

    private static boolean isBlank(String value) {
        return value == null || value.isBlank();
    }

    private static GeoPoint toDeparture(Double lat, Double lng) {
        if (lat == null && lng == null) {
            return null;
        }
        return new GeoPoint(lat, lng);
    }
}
