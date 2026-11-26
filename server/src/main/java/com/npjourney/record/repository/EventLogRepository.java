package com.npjourney.record.repository;

import com.npjourney.record.entity.EventLog;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface EventLogRepository extends JpaRepository<EventLog, Long> {

    long countByEventTypeAndJourneyId(String eventType, UUID journeyId);
}
