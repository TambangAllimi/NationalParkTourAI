package com.npjourney.theme.repository;

import com.npjourney.common.embeddable.ThemeCardCourseId;
import com.npjourney.theme.entity.ThemeCardCourse;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ThemeCardCourseRepository extends JpaRepository<ThemeCardCourse, ThemeCardCourseId> {

    @Query("select tc from ThemeCardCourse tc join fetch tc.course where tc.id.themeId = :themeId")
    List<ThemeCardCourse> findAllWithCourseByThemeId(@Param("themeId") Long themeId);
}
