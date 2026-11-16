package com.npjourney.place.service;

import com.npjourney.common.enums.PoiCategory;
import com.npjourney.common.enums.RegionName;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;

public record PlaceQuery(RegionName region, PoiCategory category, String query,
        Double minLat, Double minLng, Double maxLat, Double maxLng, int page, int size) {
    public PlaceQuery {
        query = query == null ? null : query.strip();
        int bounds = (minLat == null ? 0 : 1) + (minLng == null ? 0 : 1)
                + (maxLat == null ? 0 : 1) + (maxLng == null ? 0 : 1);
        if (page < 0 || page > 10000 || size < 1 || size > 200 || (query != null && query.length() > 100)
                || (bounds != 0 && bounds != 4) || (region == null && bounds == 0)) invalid();
        if (bounds == 4 && (!validPoint(minLat, minLng) || !validPoint(maxLat, maxLng)
                || minLat > maxLat || minLng > maxLng)) invalid();
    }

    public static RegionName region(String value) {
        if (value == null) return null;
        return switch (value.strip()) {
            case "JEONGEUP", "정읍", "NAEJANGSAN", "내장산" -> RegionName.JEONGEUP;
            case "MUJU", "무주", "DEOGYUSAN", "덕유산" -> RegionName.MUJU;
            default -> throw new BusinessException(ErrorCode.INVALID_REQUEST);
        };
    }
    public static PoiCategory category(String value) {
        if (value == null) return null;
        for (PoiCategory category : PoiCategory.values()) {
            if (category.name().equals(value.strip()) || category.dbValue().equals(value.strip())) return category;
        }
        throw new BusinessException(ErrorCode.INVALID_REQUEST);
    }
    public static boolean validPoint(Double lat, Double lng) {
        return lat != null && lng != null && Double.isFinite(lat) && Double.isFinite(lng)
                && lat >= -90 && lat <= 90 && lng >= -180 && lng <= 180 && !(lat == 0 && lng == 0);
    }
    private static void invalid() { throw new BusinessException(ErrorCode.INVALID_REQUEST); }
}
