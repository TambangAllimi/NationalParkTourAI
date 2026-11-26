package com.npjourney.pipeline.route;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.pipeline.dto.RouteResultDto;
import java.util.Optional;

/** 자동차 실제 경로 조회(지도 API). 결과 없음·실패·미설정은 예외 없이 empty. */
public interface DrivingRoute {

    Optional<RouteResultDto> drive(GeoPointDto from, GeoPointDto to);
}
