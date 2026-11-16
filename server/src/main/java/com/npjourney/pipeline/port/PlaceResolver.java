package com.npjourney.pipeline.port;

import com.npjourney.common.enums.PlaceType;
import com.npjourney.pipeline.dto.PlaceCandidateDto;

/**
 * 장소 식별자로 장소 스냅샷을 조회한다.
 *
 * <ul>
 *   <li>입력: placeType, placeRefId.</li>
 *   <li>출력: 해당 장소의 스냅샷 값 {@link PlaceCandidateDto}(엔티티를 노출하지 않는다).
 *       score 는 의미 없는 값이므로 호출자는 읽지 않는다(실제 구현은 0.0).</li>
 *   <li>실패 시 동작: 존재하지 않으면 {@code BusinessException(ErrorCode.PLACE_NOT_FOUND)}(404). 읽기 전용.</li>
 *   <li>구현 소유자: ④.</li>
 *   <li>호출자: ② JourneyEditService(ADD·REPLACE 대상 스냅샷·존재 검증).</li>
 * </ul>
 *
 * <p>구현체는 {@code @Profile("!fake")}, Fake 는 {@code com.npjourney.pipeline.fake} 의
 * {@code @Profile("fake")}.
 */
public interface PlaceResolver {

    PlaceCandidateDto resolve(PlaceType placeType, Long placeRefId);
}
