package com.npjourney.pipeline.port;

import com.npjourney.pipeline.dto.WeatherForecastDto;
import java.util.Optional;

/**
 * 좌표 기준 날씨 예보 조회. 날씨는 부가 정보다.
 *
 * <ul>
 *   <li>입력: 위도(lat), 경도(lng).</li>
 *   <li>출력: {@code Optional<WeatherForecastDto>} (잠정 정의, ④ 와 합의 전 임시).</li>
 *   <li>실패 시 동작: 연동 실패·미설정·좌표 변환 실패는 예외 없이 {@code Optional.empty()}(로그만 남김).</li>
 *   <li>구현 소유자: ④.</li>
 *   <li>호출자: ② JourneyService(JRN-06), ReplanIntentResolver(WEATHER).</li>
 * </ul>
 *
 * <p>구현체는 {@code @Profile("!fake")}, Fake 는 {@code com.npjourney.pipeline.fake} 의
 * {@code @Profile("fake")}.
 */
public interface WeatherClient {

    Optional<WeatherForecastDto> forecast(double lat, double lng);
}
