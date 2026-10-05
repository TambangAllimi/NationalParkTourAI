package com.npjourney.journey.repository;

import com.npjourney.journey.entity.JourneyItem;
import java.util.List;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface JourneyItemRepository extends JpaRepository<JourneyItem, Long> {

    List<JourneyItem> findByJourney_JourneyIdOrderBySeqNoAsc(UUID journeyId);
}
