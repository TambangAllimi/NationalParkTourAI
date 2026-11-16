package com.npjourney.pipeline.search;

import com.npjourney.common.enums.PlaceType;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.port.PlaceResolver;
import com.npjourney.place.repository.LocalPoiRepository;
import com.npjourney.place.repository.NationalParkCourseRepository;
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

    private final NationalParkCourseRepository courseRepository;
    private final LocalPoiRepository poiRepository;

    public DbPlaceResolver(NationalParkCourseRepository courseRepository, LocalPoiRepository poiRepository) {
        this.courseRepository = courseRepository;
        this.poiRepository = poiRepository;
    }

    @Override
    public PlaceCandidateDto resolve(PlaceType placeType, Long placeRefId) {
        throw new UnsupportedOperationException("S4 에서 구현");
    }
}
