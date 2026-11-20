package com.npjourney.theme.dto;

import com.npjourney.common.enums.ParkName;
import com.npjourney.theme.entity.ThemeCard;
import java.util.List;

/**
 * THM-01·02 테마 카드(CSD 8.x ThemeCardResponseDto). DB 값을 그대로 옮긴다.
 * region 이 null 이면 권역 무관 테마, imageUrl 이 null 이면 클라이언트가 기본 이미지를 쓴다. 코스가 없으면 빈 목록이다.
 */
public record ThemeCardResponseDto(
        Long themeId,
        String themeName,
        ParkName region,
        String introStory,
        String miniTimeline,
        String imageUrl,
        List<CourseSummaryResponseDto> courses) {

    public static ThemeCardResponseDto of(ThemeCard theme, List<CourseSummaryResponseDto> courses) {
        return new ThemeCardResponseDto(
                theme.getThemeId(),
                theme.getThemeName(),
                theme.getRegion(),
                theme.getIntroStory(),
                theme.getMiniTimeline(),
                theme.getImageUrl(),
                List.copyOf(courses));
    }
}
