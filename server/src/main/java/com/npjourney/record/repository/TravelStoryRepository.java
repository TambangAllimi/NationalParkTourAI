package com.npjourney.record.repository;

import com.npjourney.record.entity.TravelStory;
import java.util.Optional;
import java.util.UUID;
import org.springframework.data.jpa.repository.JpaRepository;

public interface TravelStoryRepository extends JpaRepository<TravelStory, Long> {

    Optional<TravelStory> findByJourney_JourneyId(UUID journeyId);
}
