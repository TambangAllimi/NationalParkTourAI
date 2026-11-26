package com.npjourney.place.dto;

import com.npjourney.common.enums.DataSource;
import com.npjourney.common.enums.PlaceType;

/** Null descriptions and coordinates are kept as null; no generated source attributes. */
public record PlaceDetailResponseDto(PlaceType placeType, Long placeRefId, String name, String category,
        String region, String address, Double lat, Double lng, boolean mapAvailable, String description,
        String imageUrl, String businessHours, Short priceLevel, String suitableFor, String tags,
        DataSource source, String sourceUrl, String provider, String externalId,
        String difficulty, Float distanceKm, Integer durationMin, String facilities, String restrictions) { }
