package com.npjourney.theme.repository;

import com.npjourney.common.enums.ParkName;
import com.npjourney.theme.entity.ThemeCard;
import java.util.List;
import org.springframework.data.jpa.repository.JpaRepository;

public interface ThemeCardRepository extends JpaRepository<ThemeCard, Long> {

    List<ThemeCard> findAllByOrderBySortOrderAsc();

    List<ThemeCard> findByRegionOrRegionIsNullOrderBySortOrderAsc(ParkName region);
}
