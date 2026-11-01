package com.npjourney.place.dto;

import java.util.List;

/** Search results are external records, not local_poi IDs or verified reservation URLs. */
public record NaverSearchResponseDto(Status status, String query, List<Item> items) {
    public enum Status { AVAILABLE, EMPTY, NOT_CONFIGURED, UNAVAILABLE }
    public record Item(String name, String category, String description, String address,
            String roadAddress, String link, String naverSearchUrl, Double lat, Double lng,
            boolean mapAvailable) { }
}
