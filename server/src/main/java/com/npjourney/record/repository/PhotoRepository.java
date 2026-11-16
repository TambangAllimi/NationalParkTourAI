package com.npjourney.record.repository;

import com.npjourney.record.entity.Photo;
import java.util.List;
import java.util.UUID;
import com.npjourney.common.enums.MatchStatus;
import org.springframework.data.jpa.repository.JpaRepository;

public interface PhotoRepository extends JpaRepository<Photo, Long> {

    List<Photo> findByJourney_JourneyId(UUID journeyId);

    List<Photo> findByJourney_JourneyIdAndMatchStatusNot(UUID journeyId, MatchStatus matchStatus);
}
