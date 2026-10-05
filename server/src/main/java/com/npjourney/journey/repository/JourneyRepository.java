package com.npjourney.journey.repository;

import com.npjourney.common.enums.JourneyStatus;
import com.npjourney.journey.entity.Journey;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JourneyRepository extends JpaRepository<Journey, UUID> {

    @EntityGraph(attributePaths = "items")
    Optional<Journey> findWithItemsByJourneyId(UUID journeyId);

    List<Journey> findByUser_UserIdAndStatusOrderByUpdatedAtDesc(String userId, JourneyStatus status);

    List<Journey> findByUser_UserIdOrderByUpdatedAtDesc(String userId);
}
