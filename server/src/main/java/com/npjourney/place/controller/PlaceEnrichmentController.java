package com.npjourney.place.controller;

import com.npjourney.common.dto.ApiResultDto;
import com.npjourney.place.dto.PlaceEnrichmentDto;
import com.npjourney.place.service.PlaceEnrichmentService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/places/LOCAL_POI")
@RequiredArgsConstructor
public class PlaceEnrichmentController {
    private final PlaceEnrichmentService service;

    /** Authenticated, on-demand enrichment. Does not persist third-party results. */
    @GetMapping("/{poiId}/enrichment")
    public ApiResultDto<PlaceEnrichmentDto> get(@PathVariable Long poiId) {
        return ApiResultDto.ok(service.get(poiId));
    }
}
