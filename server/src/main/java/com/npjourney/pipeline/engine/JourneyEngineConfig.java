package com.npjourney.pipeline.engine;

import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * 체류시간 설정 바인딩을 활성화한다. JourneyEngine 빈은 여기서 만들지 않는다(포트 빈이 fake 프로필에만 있음).
 */
@Configuration
@EnableConfigurationProperties(StayTimeProperties.class)
public class JourneyEngineConfig {
}
