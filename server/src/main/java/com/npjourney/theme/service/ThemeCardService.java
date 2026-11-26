package com.npjourney.theme.service;

import com.npjourney.common.enums.ParkName;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.theme.dto.ThemeCardResponseDto;
import com.npjourney.theme.entity.ThemeCard;
import com.npjourney.theme.entity.ThemeCardItem;
import com.npjourney.theme.repository.ThemeCardItemRepository;
import com.npjourney.theme.repository.ThemeCardRepository;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 테마 카드 조회(F03, THM-01·02). LLM 을 호출하지 않는 순수 조회다. */
@Service
@RequiredArgsConstructor
public class ThemeCardService {

    private final ThemeCardRepository themeCardRepository;
    private final ThemeCardItemRepository themeCardItemRepository;

    /** region 이 있으면 그 권역 전용 + 권역무관(NULL) 테마, 없으면 전체를 sort_order 순으로 돌려준다. */
    @Transactional(readOnly = true)
    public List<ThemeCardResponseDto> findAll(ParkName region) {
        List<ThemeCard> themes = region == null
                ? themeCardRepository.findAllByOrderBySortOrderAsc()
                : themeCardRepository.findByRegionOrRegionIsNullOrderBySortOrderAsc(region);
        if (themes.isEmpty()) {
            return List.of();
        }
        Map<Long, List<ThemeCardItem>> itemsByTheme = themeCardItemRepository
                .findAllWithPlaceByThemeIds(themes.stream().map(ThemeCard::getThemeId).toList()).stream()
                .collect(Collectors.groupingBy(item -> item.getThemeCard().getThemeId()));
        return themes.stream()
                .map(theme -> ThemeCardResponseDto.of(theme, itemsByTheme.getOrDefault(theme.getThemeId(), List.of())))
                .toList();
    }

    @Transactional(readOnly = true)
    public ThemeCardResponseDto findById(Long themeId) {
        ThemeCard theme = themeCardRepository.findById(themeId)
                .orElseThrow(() -> new BusinessException(ErrorCode.THEME_NOT_FOUND));
        return ThemeCardResponseDto.of(theme, themeCardItemRepository.findAllWithPlaceByThemeId(themeId));
    }
}
