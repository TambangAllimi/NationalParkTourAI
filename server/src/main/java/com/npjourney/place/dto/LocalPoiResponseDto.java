package com.npjourney.place.dto;

import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.PoiCategory;
import com.npjourney.common.enums.RegionName;

public record LocalPoiResponseDto(Long poiId, String name, RegionName region, PoiCategory category,
        String address, Double lat, Double lng, boolean mapAvailable, String businessHours,
        Short priceLevel, String suitableFor, String tags, DataSource source, String sourceUrl,
        Integer distanceFromAnchorM, String imageUrl, String description, String provider, String externalId) { }
