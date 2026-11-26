package com.npjourney.pipeline.orchestration;

import com.npjourney.pipeline.engine.JourneyEngine;
import com.npjourney.pipeline.engine.StayTimePolicy;
import com.npjourney.pipeline.port.RatingWeightProvider;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/** 포트 빈을 받아 JourneyEngine 빈을 등록한다. */
@Configuration
public class OrchestrationConfig {

    @Bean
    JourneyEngine journeyEngine(RatingWeightProvider ratingWeightProvider, StayTimePolicy stayTimePolicy) {
        return new JourneyEngine(ratingWeightProvider, stayTimePolicy);
    }
}
