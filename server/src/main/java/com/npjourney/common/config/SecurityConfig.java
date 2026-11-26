package com.npjourney.common.config;

import com.npjourney.auth.security.JsonAccessDeniedHandler;
import com.npjourney.auth.security.JsonAuthenticationEntryPoint;
import com.npjourney.auth.security.JwtConfig;
import com.npjourney.auth.security.PublicEndpoints;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Import;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.oauth2.server.resource.web.BearerTokenResolver;
import org.springframework.security.web.SecurityFilterChain;
import org.springframework.security.web.servlet.util.matcher.PathPatternRequestMatcher;

/**
 * 무상태 JWT 인증. 공개 경로는 {@link PublicEndpoints} 한 곳에서 정의하고, 관리자 경로는 임시로 denyAll,
 * 나머지는 인증이 필요하다. 401·403 은 ApiResultDto JSON 으로 응답한다.
 */
@Configuration
@Import(JwtConfig.class)
public class SecurityConfig {

    private static final String ADMIN_PATH = "/api/v1/admin/**";

    /** 가입·로그인의 BCrypt 인코더(기본 strength 10, 접두어 없는 $2a$ 해시). */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http,
            BearerTokenResolver bearerTokenResolver,
            JsonAuthenticationEntryPoint authenticationEntryPoint,
            JsonAccessDeniedHandler accessDeniedHandler) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> {
                    auth.requestMatchers(PathPatternRequestMatcher.withDefaults().matcher(ADMIN_PATH)).denyAll();
                    PublicEndpoints.PERMIT_ALL.forEach(endpoint -> auth.requestMatchers(
                            PathPatternRequestMatcher.withDefaults()
                                    .matcher(endpoint.method(), endpoint.pattern())).permitAll());
                    auth.anyRequest().authenticated();
                })
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> { })
                        .bearerTokenResolver(bearerTokenResolver)
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .exceptionHandling(handling -> handling
                        .authenticationEntryPoint(authenticationEntryPoint)
                        .accessDeniedHandler(accessDeniedHandler))
                .build();
    }
}
