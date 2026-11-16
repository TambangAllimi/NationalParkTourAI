package com.npjourney.place.dto;

import java.util.List;

public record MapPlacePageDto(List<LocalPoiResponseDto> items, int page, int size,
        long totalElements, boolean hasNext) { }
