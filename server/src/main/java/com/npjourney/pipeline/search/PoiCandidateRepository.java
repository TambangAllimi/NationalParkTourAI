package com.npjourney.pipeline.search;

import com.npjourney.common.enums.PoiCategory;
import com.npjourney.common.enums.RegionName;
import com.npjourney.place.entity.LocalPoi;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Step B-1 기준 좌표 반경 상자 안 POI 조회(읽기 전용, 경계 포함). */
public interface PoiCandidateRepository extends Repository<LocalPoi, Long> {

    @Query("""
            select p from LocalPoi p
            where p.region = :region
              and p.category in :categories
              and p.point.lat between :minLat and :maxLat
              and p.point.lng between :minLng and :maxLng
            order by p.poiId
            """)
    List<LocalPoi> findInBoundingBox(@Param("region") RegionName region,
                                     @Param("categories") Collection<PoiCategory> categories,
                                     @Param("minLat") double minLat, @Param("maxLat") double maxLat,
                                     @Param("minLng") double minLng, @Param("maxLng") double maxLng);

    /** PlaceResolver 용 단건 조회(편집·대체 후보 스냅샷). */
    Optional<LocalPoi> findById(Long id);
}
