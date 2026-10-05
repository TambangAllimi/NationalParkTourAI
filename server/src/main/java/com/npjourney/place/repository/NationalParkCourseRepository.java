package com.npjourney.place.repository;

import com.npjourney.place.entity.NationalParkCourse;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface NationalParkCourseRepository extends JpaRepository<NationalParkCourse, Long> {

    Optional<NationalParkCourse> findByExternalRef_ProviderAndExternalRef_ExternalId(String provider, String externalId);
}
