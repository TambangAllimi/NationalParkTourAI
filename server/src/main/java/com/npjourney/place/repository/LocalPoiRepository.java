package com.npjourney.place.repository;

import com.npjourney.place.entity.LocalPoi;
import java.util.Optional;
import org.springframework.data.jpa.repository.JpaRepository;

public interface LocalPoiRepository extends JpaRepository<LocalPoi, Long> {

    Optional<LocalPoi> findByExternalRef_ProviderAndExternalRef_ExternalId(String provider, String externalId);
}
