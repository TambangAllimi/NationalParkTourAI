package com.npjourney.journey.integration;

import com.npjourney.pipeline.fake.FakePlaceResolver;
import com.npjourney.place.repository.LocalPoiRepository;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;

/**
 * edit 통합 테스트 전용 포트 스텁(PlaceResolver·WeatherClient). JourneyPortStubs 와 같은 방식으로 @Primary 로 Fake 를 가린다.
 * 기존 통합 테스트의 컨텍스트에는 영향이 없다(edit 지원 클래스만 import 한다).
 */
@TestConfiguration(proxyBeanMethods = false)
public class EditPortStubs {

	@Bean
	@Primary
	ScriptablePlaceResolver scriptablePlaceResolver(LocalPoiRepository localPoiRepository) {
		// 운영 fake 프로필과 같게: 샘플 장소 → 없으면 DB의 LOCAL_POI 로 위임한다.
		return ScriptablePlaceResolver.withDelegate(new FakePlaceResolver(localPoiRepository));
	}

	@Bean
	@Primary
	ScriptableWeatherClient scriptableWeatherClient() {
		return new ScriptableWeatherClient();
	}
}
