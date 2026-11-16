package com.npjourney.record.repository;

import com.npjourney.record.entity.TravelStory;
import java.util.List;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;

/**
 * 추천 가중치용 평점 집계(AT-12). 평점이 있는 여행에서 방문이 확인된 항목(완료 표시 또는 매칭된 사진)만 세고,
 * 한 여행의 평점은 같은 장소에 한 번만 반영한다.
 */
public interface PlaceRatingRepository extends Repository<TravelStory, Long> {

    /** 장소별 (평점 합, 여행 수). 한 여행 안의 같은 장소 항목은 DISTINCT 로 한 번만 센다. */
    @Query(nativeQuery = true, value = """
            SELECT v.place_type AS place_type,
                   v.place_ref_id AS place_ref_id,
                   CAST(SUM(v.rating) AS BIGINT) AS rating_sum,
                   CAST(COUNT(*) AS BIGINT) AS rating_count
            FROM (
                SELECT DISTINCT ji.journey_id, ji.place_type, ji.place_ref_id, ts.rating
                FROM travel_story ts
                JOIN journey_item ji ON ji.journey_id = ts.journey_id
                WHERE ts.rating IS NOT NULL
                  AND (ji.is_completed = TRUE
                       OR EXISTS (SELECT 1 FROM photo p
                                  WHERE p.journey_item_id = ji.item_id
                                    AND p.match_status IN ('auto', 'manual')))
            ) v
            GROUP BY v.place_type, v.place_ref_id
            """)
    List<PlaceRatingRow> aggregateVisitedPlaceRatings();
}
