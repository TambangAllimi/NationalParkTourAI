package com.npjourney.journey.repository;

import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.journey.dto.JourneySummaryResponseDto;
import com.npjourney.journey.entity.Journey;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JourneyRepository extends JpaRepository<Journey, UUID> {

    @EntityGraph(attributePaths = "items")
    Optional<Journey> findWithItemsByJourneyId(UUID journeyId);

    List<Journey> findByUser_UserIdAndStatusOrderByUpdatedAtDesc(String userId, JourneyStatus status);

    List<Journey> findByUser_UserIdOrderByUpdatedAtDesc(String userId);

    /** 사용자의 Journey 요약을 항목 수와 함께 쿼리 1회로 읽는다(엔티티를 로드하지 않음, 최근 수정순). */
    @Query("""
            select new com.npjourney.journey.dto.JourneySummaryResponseDto(
                     j.journeyId, j.title, j.region, j.status, j.startDate, cast(count(i) as integer))
            from Journey j left join j.items i
            where j.user.userId = :userId
            group by j.journeyId, j.title, j.region, j.status, j.startDate, j.updatedAt
            order by j.updatedAt desc
            """)
    List<JourneySummaryResponseDto> findSummariesByUserId(@Param("userId") String userId);

    /** {@link #findSummariesByUserId} 에 상태 조건을 더한 조회. */
    @Query("""
            select new com.npjourney.journey.dto.JourneySummaryResponseDto(
                     j.journeyId, j.title, j.region, j.status, j.startDate, cast(count(i) as integer))
            from Journey j left join j.items i
            where j.user.userId = :userId and j.status = :status
            group by j.journeyId, j.title, j.region, j.status, j.startDate, j.updatedAt
            order by j.updatedAt desc
            """)
    List<JourneySummaryResponseDto> findSummariesByUserIdAndStatus(
            @Param("userId") String userId, @Param("status") JourneyStatus status);
}
