package com.npjourney.common.embeddable;

import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import java.io.Serializable;
import lombok.AccessLevel;
import lombok.EqualsAndHashCode;
import lombok.Getter;
import lombok.NoArgsConstructor;

/** theme_card_course 의 복합 PK. */
@Embeddable
@Getter
@EqualsAndHashCode
@NoArgsConstructor(access = AccessLevel.PROTECTED)
public class ThemeCardCourseId implements Serializable {

    @Column(name = "theme_id")
    private Long themeId;

    @Column(name = "course_id")
    private Long courseId;

    public ThemeCardCourseId(Long themeId, Long courseId) {
        this.themeId = themeId;
        this.courseId = courseId;
    }
}
