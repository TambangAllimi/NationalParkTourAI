package com.npjourney.theme.entity;

import com.npjourney.common.embeddable.ThemeCardCourseId;
import com.npjourney.place.entity.NationalParkCourse;
import jakarta.persistence.EmbeddedId;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.MapsId;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** 테마와 탐방코스의 다대다 매핑(팀 사전 큐레이션). Step B-2 의 최종 폴백에 쓰인다. */
@Entity
@Table(name = "theme_card_course")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ThemeCardCourse {

    @EmbeddedId
    private ThemeCardCourseId id;

    @MapsId("themeId")
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "theme_id")
    private ThemeCard themeCard;

    @MapsId("courseId")
    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "course_id")
    private NationalParkCourse course;

    private ThemeCardCourse(ThemeCard themeCard, NationalParkCourse course) {
        this.id = new ThemeCardCourseId(themeCard.getThemeId(), course.getCourseId());
        this.themeCard = themeCard;
        this.course = course;
    }

    public static ThemeCardCourse create(ThemeCard themeCard, NationalParkCourse course) {
        return new ThemeCardCourse(themeCard, course);
    }
}
