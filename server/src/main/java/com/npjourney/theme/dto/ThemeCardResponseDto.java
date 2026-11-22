package com.npjourney.theme.dto;

import com.npjourney.common.enums.ParkName;
import com.npjourney.theme.entity.ThemeCard;
import com.npjourney.theme.entity.ThemeCardItem;
import java.util.Arrays;
import java.util.List;

/**
 * THM-01·02 응답. D-1 카드({@code summary}, {@code tags}, {@code imageUrl})와 D-1a 상세({@code introStory},
 * {@code items}, 두 라벨)에 필요한 값을 한 모양으로 담는다. 값이 없는 필드는 null 이고 태그·일정은 빈 목록이다.
 */
public record ThemeCardResponseDto(Long themeId, String themeName, String titleEmoji, ParkName region,
        String summary, String introStory, String imageUrl, List<String> tags, String estimatedDurationLabel,
        String difficultyLabel, List<ThemeItemResponseDto> items) {

    public static ThemeCardResponseDto of(ThemeCard theme, List<ThemeCardItem> items) {
        return new ThemeCardResponseDto(theme.getThemeId(), theme.getThemeName(), theme.getTitleEmoji(),
                theme.getRegion(), theme.getSummary(), theme.getIntroStory(), theme.getImageUrl(),
                splitTags(theme.getTags()), theme.getEstimatedDurationLabel(),
                theme.getDifficultyLabel() == null ? null : theme.getDifficultyLabel().dbValue(),
                items.stream().map(ThemeItemResponseDto::from).toList());
    }

    private static List<String> splitTags(String tags) {
        if (tags == null || tags.isBlank()) {
            return List.of();
        }
        return Arrays.stream(tags.split(",")).map(String::strip).filter(tag -> !tag.isEmpty()).toList();
    }
}
