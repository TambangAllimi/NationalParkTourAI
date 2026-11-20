package com.npjourney.theme.repository;

import com.npjourney.theme.entity.ThemeCardItem;
import java.util.Collection;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface ThemeCardItemRepository extends JpaRepository<ThemeCardItem, Long> {

    /** 테마의 미니 일정을 순서대로 조회한다. 코스·POI 는 둘 중 하나만 채워져 있다. */
    @Query("""
            select i from ThemeCardItem i
            left join fetch i.course
            left join fetch i.poi
            where i.themeCard.themeId = :themeId
            order by i.seqNo
            """)
    List<ThemeCardItem> findAllWithPlaceByThemeId(@Param("themeId") Long themeId);

    /** 여러 테마의 미니 일정을 한 번에 조회한다(목록 N+1 방지). 테마별 seq_no 순이다. */
    @Query("""
            select i from ThemeCardItem i
            left join fetch i.course
            left join fetch i.poi
            where i.themeCard.themeId in :themeIds
            order by i.themeCard.themeId, i.seqNo
            """)
    List<ThemeCardItem> findAllWithPlaceByThemeIds(@Param("themeIds") Collection<Long> themeIds);
}
