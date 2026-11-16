package com.npjourney.pipeline.route;

import com.npjourney.common.enums.TransportType;
import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import com.npjourney.pipeline.port.TravelTimeService;
import java.util.List;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

/**
 * TravelTimeService 실구현(Step C). 길찾기 API 를 붙이기 전까지 모든 구간을 {@link TravelTimeEstimator} 로
 * 추정한다(estimated=true). origin↔각 후보, 후보i→후보j 구간을 빠짐없이 채운다.
 */
@Component
@Profile("!fake")
public class EstimatedTravelTimeService implements TravelTimeService {

    @Override
    public TravelTimeMatrix buildMatrix(GeoPointDto origin, List<PlaceCandidateDto> candidates, TransportType transport) {
        throw new UnsupportedOperationException("S4 에서 구현");
    }
}
