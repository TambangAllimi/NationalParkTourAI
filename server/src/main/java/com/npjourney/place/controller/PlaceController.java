package com.npjourney.place.controller;

import com.npjourney.common.dto.ApiResultDto;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.place.client.NaverLocalSearchClient;
import com.npjourney.place.dto.LocalPoiResponseDto;
import com.npjourney.place.dto.MapPlacePageDto;
import com.npjourney.place.dto.NaverSearchResponseDto;
import com.npjourney.place.dto.PlaceDetailResponseDto;
import com.npjourney.place.service.PlaceQuery;
import com.npjourney.place.service.PlaceReadService;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/api/v1/places")
@RequiredArgsConstructor
public class PlaceController {
    private final PlaceReadService places;
    private final NaverLocalSearchClient naver;

    @GetMapping("/search")
    public ApiResultDto<NaverSearchResponseDto> search(@RequestParam String query,
            @RequestParam(defaultValue="5") int display, @RequestParam(defaultValue="random") String sort) {
        return ApiResultDto.ok(naver.search(query,display,sort));
    }

    @GetMapping("/map")
    public ApiResultDto<MapPlacePageDto> map(@RequestParam(required=false) String region,
            @RequestParam(required=false) String category, @RequestParam(required=false) String query,
            @RequestParam(required=false) Double minLat, @RequestParam(required=false) Double minLng,
            @RequestParam(required=false) Double maxLat, @RequestParam(required=false) Double maxLng,
            @RequestParam(defaultValue="0") int page, @RequestParam(defaultValue="100") int size) {
        return ApiResultDto.ok(places.map(new PlaceQuery(PlaceQuery.region(region),PlaceQuery.category(category),
                query,minLat,minLng,maxLat,maxLng,page,size)));
    }

    @GetMapping("/local")
    public ApiResultDto<List<LocalPoiResponseDto>> local(@RequestParam UUID journeyId,
            @RequestParam(required=false) String category, @RequestParam(defaultValue="0") int page,
            @RequestParam(defaultValue="100") int size) {
        return ApiResultDto.ok(places.nearby(journeyId,category,page,size));
    }

    @GetMapping("/{placeType}/{placeRefId}")
    public ApiResultDto<PlaceDetailResponseDto> detail(@PathVariable String placeType, @PathVariable long placeRefId) {
        PlaceType type;
        try { type = PlaceType.valueOf(placeType); }
        catch (IllegalArgumentException invalid) { throw new BusinessException(ErrorCode.INVALID_REQUEST); }
        return ApiResultDto.ok(places.detail(type,placeRefId));
    }
}
