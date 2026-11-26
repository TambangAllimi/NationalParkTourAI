package com.npjourney.journey.repository;

import com.npjourney.journey.entity.JourneyEditLog;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JourneyEditLogRepository extends JpaRepository<JourneyEditLog, Long> {

    List<JourneyEditLog> findByJourney_JourneyIdOrderByCreatedAtDesc(UUID journeyId);
}
