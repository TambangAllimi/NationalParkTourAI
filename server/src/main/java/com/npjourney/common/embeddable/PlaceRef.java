package com.npjourney.common.embeddable;

import com.npjourney.common.enums.PlaceType;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** journey_item 의 다형 참조. DB FK 는 없고 존재 검증은 PlaceResolver 가 맡는다. */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class PlaceRef {

    @Column(name = "place_type", nullable = false)
    private PlaceType placeType;

    @Column(name = "place_ref_id", nullable = false)
    private Long placeRefId;

    public PlaceRef(PlaceType placeType, Long placeRefId) {
        this.placeType = placeType;
        this.placeRefId = placeRefId;
    }
}
