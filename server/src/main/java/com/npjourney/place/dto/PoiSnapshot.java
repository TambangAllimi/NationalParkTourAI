package com.npjourney.place.dto;

import com.npjourney.common.enums.PoiCategory;

/** Detached DB values: external HTTP calls never hold a database transaction open. */
public record PoiSnapshot(Long poiId, String name, String region, PoiCategory category,
        String address, Double lat, Double lng, String imageUrl, String description,
        String provider, String externalId) { }
