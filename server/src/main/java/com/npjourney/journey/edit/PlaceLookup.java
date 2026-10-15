package com.npjourney.journey.edit;

import com.npjourney.common.enums.PlaceType;
import com.npjourney.pipeline.dto.PlaceCandidateDto;

/**
 * 장소 식별자로 스냅샷을 찾는 함수. 운영에서는 PlaceResolver 가 이 역할이고(메서드 참조로 넘긴다),
 * EditOperationApplier 가 포트를 직접 알지 않도록 분리한다. 없으면 PLACE_NOT_FOUND 를 던진다.
 */
@FunctionalInterface
public interface PlaceLookup {

    PlaceCandidateDto resolve(PlaceType placeType, Long placeRefId);
}
