package com.npjourney.pipeline.fake;

import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.port.PlaceResolver;
import java.util.Objects;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/** 샘플 장소 6곳에서만 조회하는 Fake. 그 밖의 장소는 PLACE_NOT_FOUND. */
@Profile("fake")
@Component
public class FakePlaceResolver implements PlaceResolver {

    @Override
    public PlaceCandidateDto resolve(PlaceType placeType, Long placeRefId) {
        Objects.requireNonNull(placeType, "placeType");
        Objects.requireNonNull(placeRefId, "placeRefId");
        return FakePlaceData.find(placeType, placeRefId)
                .orElseThrow(() -> new BusinessException(ErrorCode.PLACE_NOT_FOUND));
    }
}
