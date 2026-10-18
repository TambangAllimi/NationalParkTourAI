package com.npjourney.journey.repository;

import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.common.enums.ReasonStatus;
import com.npjourney.journey.dto.JourneySummaryResponseDto;
import com.npjourney.journey.dto.StalePendingJourneyDto;
import com.npjourney.journey.entity.Journey;
import com.npjourney.user.policy.SessionSignal;
import jakarta.persistence.LockModeType;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

public interface JourneyRepository extends JpaRepository<Journey, UUID> {

    @EntityGraph(attributePaths = "items")
    Optional<Journey> findWithItemsByJourneyId(UUID journeyId);

    /**
     * 편집 적용의 첫 단계: Journey 행만 쓰기 잠금으로 읽는다. 항목 fetch join 에는 FOR UPDATE 를 붙일 수 없으므로
     * 잠근 뒤 같은 영속성 컨텍스트에서 항목을 읽는다.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select j from Journey j where j.journeyId = :journeyId")
    Optional<Journey> lockByJourneyId(@Param("journeyId") UUID journeyId);

    /** 편집 이력(어떤 유형이든)이 한 건이라도 있으면 true. Step E 결과의 seqNo 경합 가드 전용. */
    @Query("select count(l) > 0 from JourneyEditLog l where l.journey.journeyId = :journeyId")
    boolean hasEditLog(@Param("journeyId") UUID journeyId);

    /** 시작 전이 확인: 같은 사용자의 다른 Journey 가 해당 상태인지. */
    boolean existsByUser_UserIdAndStatusAndJourneyIdNot(String userId, JourneyStatus status, UUID journeyId);

    /** 프로필 승격 입력: 사용자의 해당 상태 Journey 들의 세션 조건. 세션이 없는 Journey 는 제외(내부 조인). */
    @Query("""
            select new com.npjourney.user.policy.SessionSignal(s.travelStyle, s.transport)
            from Journey j join j.session s
            where j.user.userId = :userId and j.status = :status
            """)
    List<SessionSignal> findSessionSignalsByUserIdAndStatus(@Param("userId") String userId,
            @Param("status") JourneyStatus status);

    /** 오래된 PENDING 조회: reasonStatus 와 cutoff 는 파라미터로 바인딩한다. */
    @Query("""
            select new com.npjourney.journey.dto.StalePendingJourneyDto(j.journeyId, u.userId, s.sessionId)
            from Journey j left join j.user u left join j.session s
            where j.reasonStatus = :reasonStatus and j.updatedAt < :cutoff
            order by j.updatedAt asc, j.journeyId asc
            """)
    List<StalePendingJourneyDto> findStalePendingReasons(@Param("reasonStatus") ReasonStatus reasonStatus,
            @Param("cutoff") OffsetDateTime cutoff);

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
