package com.npjourney.auth.security;

import java.time.Clock;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import tools.jackson.databind.ObjectMapper;

/**
 * A-1 뼈대. 기존 테스트를 GREEN 으로 유지하려고 JwtEncoder 는 호출 시 예외를 던지는 임시 빈이다.
 * A-2 에서 Nimbus HS256 JwtEncoder·JwtDecoder 로 교체하고 SecurityConfig 가 @Import 한다.
 */
@Configuration
@EnableConfigurationProperties(JwtProperties.class)
public class JwtConfig {

    @Bean
    JwtEncoder jwtEncoder() {
        return parameters -> {
            throw new UnsupportedOperationException("not implemented");
        };
    }

    @Bean
    @ConditionalOnMissingBean
    Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    BearerTokenResolver bearerTokenResolver() {
        return new PublicPathBearerTokenResolver();
    }

    @Bean
    JsonAuthenticationEntryPoint jsonAuthenticationEntryPoint(ObjectMapper objectMapper) {
        return new JsonAuthenticationEntryPoint(objectMapper);
    }

    @Bean
    JsonAccessDeniedHandler jsonAccessDeniedHandler(ObjectMapper objectMapper) {
        return new JsonAccessDeniedHandler(objectMapper);
    }
}
