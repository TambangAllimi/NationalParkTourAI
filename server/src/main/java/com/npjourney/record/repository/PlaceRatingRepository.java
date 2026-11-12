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

    /** S2 뼈대: 빈 결과를 돌려주는 자리표시 쿼리(컨텍스트 기동용). S5 에서 실제 집계로 바꾼다. */
    @Query(nativeQuery = true, value = """
            SELECT CAST(NULL AS TEXT) AS place_type, CAST(NULL AS BIGINT) AS place_ref_id,
                   CAST(NULL AS BIGINT) AS rating_sum, CAST(NULL AS BIGINT) AS rating_count
            WHERE FALSE
            """)
    List<PlaceRatingRow> aggregateVisitedPlaceRatings();
}
