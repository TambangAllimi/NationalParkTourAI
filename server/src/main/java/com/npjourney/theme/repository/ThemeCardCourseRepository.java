package com.npjourney.theme.repository;

import com.npjourney.common.embeddable.ThemeCardCourseId;
import com.npjourney.theme.entity.ThemeCardCourse;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ThemeCardCourseRepository extends JpaRepository<ThemeCardCourse, ThemeCardCourseId> {

    @Query("select tc from ThemeCardCourse tc join fetch tc.course where tc.id.themeId = :themeId")
    List<ThemeCardCourse> findAllWithCourseByThemeId(@Param("themeId") Long themeId);

    /** THM-01 목록용: 여러 테마의 코스를 한 번에 읽는다(테마마다 따로 조회하지 않게). */
    @Query("select tc from ThemeCardCourse tc join fetch tc.course where tc.id.themeId in :themeIds")
    List<ThemeCardCourse> findAllWithCourseByThemeIdIn(@Param("themeIds") Collection<Long> themeIds);
}
