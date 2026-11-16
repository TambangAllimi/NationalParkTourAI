package com.npjourney.pipeline.port;

import com.npjourney.common.enums.PlaceType;

/**
 * 장소 평점 가중치 제공. 엔진이 {@code score × weightOf(...)} 로 최종 선택 점수를 만든다.
 *
 * <ul>
 *   <li>입력: placeType, placeRefId.</li>
 *   <li>출력: double 가중치. 0.0 이상, 1.0 = 중립(기본값). 값이 클수록 후보 선택 점수에 더 크게 곱해진다.</li>
 *   <li>실패 시 동작: 이력 없음·집계 실패·알 수 없는 장소는 1.0 을 돌려준다(예외 금지).
 *       후보 수만큼 반복 호출되므로 호출당 DB·네트워크 왕복을 만들지 않는다(집계 캐시).</li>
 *   <li>구현 소유자: ③.</li>
 *   <li>호출자: ② JourneyEngine(pipeline.engine).</li>
 * </ul>
 *
 * <p>구현체는 {@code @Profile("!fake")}, Fake 는 {@code com.npjourney.pipeline.fake} 의
 * {@code @Profile("fake")}.
 */
public interface RatingWeightProvider {

    double weightOf(PlaceType placeType, Long placeRefId);
}
