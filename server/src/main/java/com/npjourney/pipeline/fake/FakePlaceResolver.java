package com.npjourney.pipeline.fake;

import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.port.PlaceResolver;
import com.npjourney.pipeline.search.PlaceCandidateMapper;
import com.npjourney.place.repository.LocalPoiRepository;
import java.util.Objects;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** 샘플 장소를 먼저 조회하고, 샘플에 없는 LOCAL_POI는 DB에서 찾는다. */
@Profile("fake")
@Component
public class FakePlaceResolver implements PlaceResolver {

    private final LocalPoiRepository localPoiRepository;

    public FakePlaceResolver(LocalPoiRepository localPoiRepository) {
        this.localPoiRepository = localPoiRepository;
    }

    @Override
    public PlaceCandidateDto resolve(PlaceType placeType, Long placeRefId) {
        Objects.requireNonNull(placeType, "placeType");
        Objects.requireNonNull(placeRefId, "placeRefId");

        var place = FakePlaceData.find(placeType, placeRefId);

        if (placeType == PlaceType.LOCAL_POI) {
            place = place.or(() -> localPoiRepository.findById(placeRefId)
                    .map(poi -> PlaceCandidateMapper.fromPoi(poi, 0.0)));
        }

        return place.orElseThrow(() -> new BusinessException(ErrorCode.PLACE_NOT_FOUND));
    }
}
