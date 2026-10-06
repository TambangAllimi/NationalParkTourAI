package com.npjourney.pipeline.port;

import com.npjourney.pipeline.dto.GeocodeResultDto;
import java.util.Optional;

/**
 * 주소 문자열을 좌표로 변환한다.
 *
 * <ul>
 *   <li>입력: 주소 문자열(개인 정보일 수 있으므로 로그에 원문을 남기지 않는다).</li>
 *   <li>출력: {@code Optional<GeocodeResultDto>}.</li>
 *   <li>실패 시 동작: 결과 없음·연동 실패·미설정은 예외 없이 {@code Optional.empty()}.
 *       호출자(② PlanInput 조립)는 empty 이면 권역 대표 좌표로 대체해 진행한다.</li>
 *   <li>구현 소유자: ④.</li>
 *   <li>호출자: ② JourneyOrchestrator(PlanInput 조립: 출발지 좌표가 없을 때). ④ 자신의 적재도 사용한다.</li>
 * </ul>
 *
 * <p>구현체는 {@code @Profile("!fake")}, Fake 는 {@code com.npjourney.pipeline.fake} 의
 * {@code @Profile("fake")}.
 */
public interface GeocodeClient {

    Optional<GeocodeResultDto> geocode(String address);
}
