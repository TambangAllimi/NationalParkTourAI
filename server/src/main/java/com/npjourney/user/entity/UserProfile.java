package com.npjourney.user.entity;

import com.npjourney.common.entity.BaseTimeEntity;
import com.npjourney.common.enums.StaminaLevel;
import com.npjourney.common.enums.TransportType;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.MapsId;
import jakarta.persistence.OneToOne;
import jakarta.persistence.Table;
import java.util.List;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 지속적으로 기억하는 개인화 정보(F02). AppUser 와 1:1 이고 PK 가 곧 FK 이다. */
@Entity
@Table(name = "user_profile")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class UserProfile extends BaseTimeEntity {

    @Id
    @Column(name = "user_id")
    private String userId;

    @MapsId
    @OneToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "user_id")
    private AppUser user;

    @Column(name = "stamina_level")
    private StaminaLevel staminaLevel;

    @Column(name = "travel_style")
    private String travelStyle;

    @Column(name = "food_pref")
    private String foodPref;

    @Column(name = "mobility_pref")
    private TransportType mobilityPref;

    @Column(name = "interests")
    private String interests;

    private UserProfile(AppUser user) {
        this.user = user;
    }

    public static UserProfile create(AppUser user) {
        return new UserProfile(user);
    }

    public void update(StaminaLevel staminaLevel, String travelStyle, String foodPref,
                       TransportType mobilityPref, String interests) {
        this.staminaLevel = staminaLevel;
        this.travelStyle = travelStyle;
        this.foodPref = foodPref;
        this.mobilityPref = mobilityPref;
        this.interests = interests;
    }

    /** 반복된 값을 승격한다: 태그는 기존 값 뒤에 없는 것만 덧붙이고, 이동수단은 비어 있을 때만 채운다. 바뀌었으면 true. */
    public boolean applyPromotion(List<String> travelStyleTags, TransportType mobilityPrefOrNull) {
        throw new UnsupportedOperationException("not implemented");
    }
}
