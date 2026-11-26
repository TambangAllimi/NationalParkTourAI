package com.npjourney.pipeline.search;

import com.npjourney.common.embeddable.GeoPoint;
import com.npjourney.common.enums.PlaceType;
import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.port.PlaceResolver;
import java.util.Objects;
import java.util.Optional;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

/**
 * PlaceResolver 실구현. 코스·POI 를 DB 에서 찾아 후보 검색과 같은 모양의 스냅샷으로 돌려준다.
 * 없거나 좌표가 없는 장소는 PLACE_NOT_FOUND 다(좌표 없는 장소는 일정에 넣을 수 없다).
 */
@Component
@Profile("!fake")
@Transactional(readOnly = true)
public class DbPlaceResolver implements PlaceResolver {

    /** 단건 조회는 검색 점수가 없다. */
    private static final double UNSCORED = 0.0;

    private final CourseCandidateRepository courseRepository;
    private final PoiCandidateRepository poiRepository;

    public DbPlaceResolver(CourseCandidateRepository courseRepository, PoiCandidateRepository poiRepository) {
        this.courseRepository = courseRepository;
        this.poiRepository = poiRepository;
    }

    @Override
    public PlaceCandidateDto resolve(PlaceType placeType, Long placeRefId) {
        Objects.requireNonNull(placeType, "placeType");
        Objects.requireNonNull(placeRefId, "placeRefId");
        Optional<PlaceCandidateDto> resolved = switch (placeType) {
            case PARK_COURSE -> courseRepository.findById(placeRefId)
                    .filter(course -> hasCoordinates(course.getPoint()))
                    .map(course -> PlaceCandidateMapper.fromCourse(course, UNSCORED));
            case LOCAL_POI -> poiRepository.findById(placeRefId)
                    .filter(poi -> hasCoordinates(poi.getPoint()))
                    .map(poi -> PlaceCandidateMapper.fromPoi(poi, UNSCORED));
        };
        return resolved.orElseThrow(() -> new BusinessException(ErrorCode.PLACE_NOT_FOUND));
    }

    private static boolean hasCoordinates(GeoPoint point) {
        return point != null && point.getLat() != null && point.getLng() != null;
    }
}
