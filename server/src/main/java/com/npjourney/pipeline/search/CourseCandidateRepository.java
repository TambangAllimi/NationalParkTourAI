package com.npjourney.pipeline.search;

import com.npjourney.common.enums.Difficulty;
import com.npjourney.common.enums.ParkName;
import com.npjourney.place.entity.NationalParkCourse;
import java.util.Collection;
import java.util.List;
import java.util.Optional;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.Repository;
import org.springframework.data.repository.query.Param;

/** Step B 코스 후보 조회(읽기 전용). 정렬·상한은 서비스가 점수로 처리한다. */
public interface CourseCandidateRepository extends Repository<NationalParkCourse, Long> {

    @Query("""
            select c from NationalParkCourse c
            where c.parkName = :parkName
              and c.difficulty in :difficulties
            order by c.courseId
            """)
    List<NationalParkCourse> findCandidates(@Param("parkName") ParkName parkName,
                                            @Param("difficulties") Collection<Difficulty> difficulties);

    /** PlaceResolver 용 단건 조회(편집·대체 후보 스냅샷). */
    Optional<NationalParkCourse> findById(Long id);
}
