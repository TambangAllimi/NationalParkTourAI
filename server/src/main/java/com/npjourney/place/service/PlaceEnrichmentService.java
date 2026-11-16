package com.npjourney.place.service;

import com.npjourney.pipeline.client.PlaceEnrichmentClient;
import com.npjourney.place.dto.PlaceEnrichmentDto;
import com.npjourney.place.dto.PlaceEnrichmentDto.Media;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;

@Service
@RequiredArgsConstructor
public class PlaceEnrichmentService {
    private final PoiSnapshotReader reader;
    private final PlaceEnrichmentClient client;
    private final Clock clock;
    private final Map<Long, PlaceEnrichmentDto> cache = new ConcurrentHashMap<>();

    public PlaceEnrichmentDto get(Long id) {
        var poi = reader.read(id); // Verify existence even on cache hits.
        Instant now = clock.instant();
        var hit = cache.get(id);
        if (hit != null && hit.place().equals(poi) && hit.fetchedAt().plus(Duration.ofMinutes(5)).isAfter(now)) return hit;
        var naver = client.naver(poi);
        var tour = client.tour(poi);
        String description = first(poi.description(), tour.description(), naver.description());
        Map<String, Media> images = new LinkedHashMap<>();
        String existing = PlaceEnrichmentClient.safeUrl(poi.imageUrl());
        if (existing != null) images.put(existing, new Media(existing, null, null, null, poi.provider()));
        for (Media image : tour.images()) images.putIfAbsent(image.url(), image);
        var result = new PlaceEnrichmentDto(poi, naver, tour, description, new ArrayList<>(images.values()), now);
        if (cache.size() >= 512) cache.clear();
        cache.put(id, result);
        return result;
    }

    private static String first(String... values) {
        for (String value : values) if (value != null && !value.isBlank()) return value;
        return null;
    }
}
