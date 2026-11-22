package com.npjourney.theme.entity;

import com.npjourney.common.enums.PlaceType;
import com.npjourney.place.entity.LocalPoi;
import com.npjourney.place.entity.NationalParkCourse;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * 테마 카드의 순서 있는 일정 구성 한 줄(D-1a 미니 일정). 국립공원 코스 또는 지역 콘텐츠 중 정확히 하나를 가리킨다.
 * Step B-2 의 최종 폴백(테마 카드)에도 쓰인다.
 */
@Entity
@Table(name = "theme_card_item")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ThemeCardItem {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    @Column(name = "item_id")
    private Long itemId;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "theme_id", nullable = false)
    private ThemeCard themeCard;

    @Column(name = "seq_no", nullable = false)
    private int seqNo;

    @Column(name = "place_type", nullable = false)
    private PlaceType placeType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "course_id")
    private NationalParkCourse course;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "poi_id")
    private LocalPoi poi;

    @Column(name = "stay_minutes")
    private Integer stayMinutes;

    private ThemeCardItem(ThemeCard themeCard, int seqNo, PlaceType placeType, NationalParkCourse course,
                          LocalPoi poi, Integer stayMinutes) {
        this.themeCard = themeCard;
        this.seqNo = seqNo;
        this.placeType = placeType;
        this.course = course;
        this.poi = poi;
        this.stayMinutes = stayMinutes;
    }

    public static ThemeCardItem ofCourse(ThemeCard themeCard, int seqNo, NationalParkCourse course,
                                         Integer stayMinutes) {
        return new ThemeCardItem(themeCard, seqNo, PlaceType.PARK_COURSE, course, null, stayMinutes);
    }

    public static ThemeCardItem ofPoi(ThemeCard themeCard, int seqNo, LocalPoi poi, Integer stayMinutes) {
        return new ThemeCardItem(themeCard, seqNo, PlaceType.LOCAL_POI, null, poi, stayMinutes);
    }
}
