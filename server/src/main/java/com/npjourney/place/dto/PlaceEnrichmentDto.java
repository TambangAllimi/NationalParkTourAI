package com.npjourney.place.dto;

import java.time.Instant;
import java.util.List;

public record PlaceEnrichmentDto(PoiSnapshot place, NaverPlace naver, TourDetails tour,
        String description, List<Media> images, Instant fetchedAt) {
    public enum Status { AVAILABLE, EMPTY, NOT_CONFIGURED, UNAVAILABLE, NOT_MATCHED, AMBIGUOUS }
    public record NaverPlace(Status status, String category, String description, String link) { }
    public record Media(String url, String caption, String copyrightType, String attribution, String source) { }
    public record TourDetails(Status status, String contentId, String description, String firstMenu,
            String menu, List<Media> images, List<Media> menuImages, boolean imagesTruncated,
            Status introStatus, Status imageStatus, Status menuImageStatus) {
        public static TourDetails absent(Status status) {
            return new TourDetails(status, null, null, null, null, List.of(), List.of(), false, status, status, status);
        }
    }
}
