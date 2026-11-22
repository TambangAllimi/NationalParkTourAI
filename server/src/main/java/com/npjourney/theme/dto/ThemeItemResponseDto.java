package com.npjourney.theme.dto;

import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.theme.entity.ThemeCardItem;

/**
 * 테마 카드 미니 일정(D-1a)의 한 줄. {@code placeType}·{@code placeRefId}는 journey_item 과 같은 규칙이라
 * 장소 상세 API(/places/{placeType}/{placeRefId})로 바로 이어진다.
 */
public record ThemeItemResponseDto(int seqNo, PlaceType placeType, Long placeRefId, String name,
        PlaceCategory category, Integer stayMinutes) {

    public static ThemeItemResponseDto from(ThemeCardItem item) {
        if (item.getPlaceType() == PlaceType.PARK_COURSE) {
            return new ThemeItemResponseDto(item.getSeqNo(), PlaceType.PARK_COURSE,
                    item.getCourse().getCourseId(), item.getCourse().getCourseName(), PlaceCategory.TRAIL,
                    item.getStayMinutes());
        }
        return new ThemeItemResponseDto(item.getSeqNo(), PlaceType.LOCAL_POI, item.getPoi().getPoiId(),
                item.getPoi().getName(), PlaceCategory.from(item.getPoi().getCategory()), item.getStayMinutes());
    }
}
