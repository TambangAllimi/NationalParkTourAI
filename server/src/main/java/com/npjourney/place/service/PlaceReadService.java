package com.npjourney.place.service;

import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.enums.ParkName;
import com.npjourney.common.enums.PlaceCategory;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUserProvider;
import com.npjourney.journey.repository.JourneyRepository;
import com.npjourney.pipeline.client.PlaceEnrichmentClient;
import com.npjourney.place.dto.LocalPoiResponseDto;
import com.npjourney.place.dto.MapPlacePageDto;
import com.npjourney.place.dto.PlaceDetailResponseDto;
import com.npjourney.place.repository.LocalPoiMapRepository;
import com.npjourney.place.repository.LocalPoiRepository;
import com.npjourney.place.repository.NationalParkCourseRepository;
import java.util.List;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class PlaceReadService {
    private final LocalPoiMapRepository mapRepository;
    private final LocalPoiRepository pois;
    private final NationalParkCourseRepository courses;
    private final JourneyRepository journeys;
    private final CurrentUserProvider currentUser;

    public MapPlacePageDto map(PlaceQuery query) { return mapRepository.search(query,null,null); }

    /** PLC-01: owner check before reading private journey coordinates. No fabricated anchor. */
    public List<LocalPoiResponseDto> nearby(UUID journeyId, String category, int page, int size) {
        var filter = PlaceQuery.category(category);
        if (page < 0 || page > 10000 || size < 1 || size > 200) throw new BusinessException(ErrorCode.INVALID_REQUEST);
        var journey = journeys.findWithItemsByJourneyId(journeyId)
                .orElseThrow(() -> new BusinessException(ErrorCode.JOURNEY_NOT_FOUND));
        currentUser.assertOwner(journey.getUser() == null ? null : journey.getUser().getUserId());
        GeoPoint anchor = journey.getItems().stream()
                .filter(item -> item.getCategory() == PlaceCategory.TRAIL && located(item.getPoint()))
                .map(item -> item.getPoint()).findFirst().orElse(null);
        if (anchor == null) anchor = journey.getItems().stream().map(item -> item.getPoint())
                .filter(PlaceReadService::located).findFirst().orElse(null);
        if (anchor == null && located(journey.getOrigin())) anchor = journey.getOrigin();
        if (anchor == null) return List.of();
        double lat = anchor.getLat(), lng = anchor.getLng();
        double latDelta=5000d/111320d, lngDelta=latDelta/Math.max(0.01,Math.cos(Math.toRadians(lat)));
        var region = PlaceQuery.region(journey.getRegion() == ParkName.NAEJANGSAN ? "JEONGEUP" : "MUJU");
        return mapRepository.search(new PlaceQuery(region,filter,null,
                Math.max(-90,lat-latDelta),Math.max(-180,lng-lngDelta),
                Math.min(90,lat+latDelta),Math.min(180,lng+lngDelta),page,size),lat,lng).items();
    }

    public PlaceDetailResponseDto detail(PlaceType type, long id) {
        if (id <= 0) throw new BusinessException(ErrorCode.INVALID_REQUEST);
        if (type == PlaceType.LOCAL_POI) {
            var poi = pois.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.PLACE_NOT_FOUND));
            var p=poi.getPoint(); var source=poi.getSourceInfo(); var ref=poi.getExternalRef();
            return new PlaceDetailResponseDto(type,id,poi.getName(),poi.getCategory().name(),poi.getRegion().name(),
                    poi.getAddress(),lat(p),lng(p),located(p),poi.getDescription(),
                    PlaceEnrichmentClient.safeUrl(poi.getImageUrl()),poi.getBusinessHours(),poi.getPriceLevel(),
                    poi.getSuitableFor(),poi.getTags(),source == null ? null : source.getSource(),
                    source == null ? null : PlaceEnrichmentClient.safeUrl(source.getSourceUrl()),
                    ref == null ? null : ref.getProvider(),ref == null ? null : ref.getExternalId(),
                    null,null,null,null,null);
        }
        var course = courses.findById(id).orElseThrow(() -> new BusinessException(ErrorCode.PLACE_NOT_FOUND));
        var p=course.getPoint(); var source=course.getSourceInfo(); var ref=course.getExternalRef();
        return new PlaceDetailResponseDto(type,id,course.getCourseName(),"TRAIL",course.getRegion() == null ? null : course.getRegion().name(),
                null,lat(p),lng(p),located(p),course.getDescription(),PlaceEnrichmentClient.safeUrl(course.getImageUrl()),
                course.getOperatingHours(),null,null,null,source == null ? null : source.getSource(),
                source == null ? null : PlaceEnrichmentClient.safeUrl(source.getSourceUrl()),
                ref == null ? null : ref.getProvider(),ref == null ? null : ref.getExternalId(),
                course.getDifficulty().name(),course.getDistanceKm(),course.getDurationMin(),course.getFacilities(),course.getRestrictions());
    }
    private static boolean located(GeoPoint p) { return p != null && PlaceQuery.validPoint(p.getLat(),p.getLng()); }
    private static Double lat(GeoPoint p) { return located(p) ? p.getLat() : null; }
    private static Double lng(GeoPoint p) { return located(p) ? p.getLng() : null; }
}
