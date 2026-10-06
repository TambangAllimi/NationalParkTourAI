package com.npjourney.pipeline.port;

import com.npjourney.common.dto.GeoPointDto;
import com.npjourney.common.enums.TransportType;
import com.npjourney.pipeline.dto.PlaceCandidateDto;
import com.npjourney.pipeline.dto.TravelTimeMatrix;
import java.util.List;

/**
 * Step C: 장소 간 이동시간 행렬을 만든다.
 *
 * <ul>
 *   <li>입력: origin, 후보 목록, transport.</li>
 *   <li>출력: {@link TravelTimeMatrix}. origin→각 후보, 후보i→후보j(i≠j), 각 후보→origin(returnPoint 기본값=origin)
 *       구간을 빠짐없이 담는다. 구간마다 estimated 를 표시한다.</li>
 *   <li>실패 시 동작: 지도 API 장애·한도 초과·미사용은 예외 없이 해당 구간을 Haversine 근사치
 *       estimated=true 로 채운다. 후보가 많아 먼 후보를 걸러낸 구간도 근사치로 채운다(누락 금지).
 *       근사 계산조차 불가능한 극단적 경우만 {@code BusinessException(ErrorCode.ROUTE_CALL_FAILED)}.
 *       후보 빈 목록이면 {@code TravelTimeMatrix.empty()}.</li>
 *   <li>구현 소유자: ④.</li>
 *   <li>호출자: ② JourneyOrchestrator, JourneyEditService.</li>
 * </ul>
 *
 * <p>구현체는 {@code @Profile("!fake")}, Fake 는 {@code com.npjourney.pipeline.fake} 의
 * {@code @Profile("fake")}.
 */
public interface TravelTimeService {

    TravelTimeMatrix buildMatrix(GeoPointDto origin, List<PlaceCandidateDto> candidates, TransportType transport);
}
