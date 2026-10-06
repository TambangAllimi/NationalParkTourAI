package com.npjourney.common.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.security.web.SecurityFilterChain;

/**
 * S0 임시 설정: 모든 요청 허용, 무상태, CSRF 해제.
 * 인증 슬라이스(JWT 필터, 401·403 응답, 공개 경로)가 이 파일을 교체한다.
 */
@Configuration
public class SecurityConfig {

    /** A-1 에서 추가. 가입·로그인의 BCrypt 인코더(기본 strength 10, 접두어 없는 $2a$ 해시). */
    @Bean
    PasswordEncoder passwordEncoder() {
        return new BCryptPasswordEncoder();
    }

    @Bean
    SecurityFilterChain filterChain(HttpSecurity http) throws Exception {
        return http
                .csrf(csrf -> csrf.disable())
                .sessionManagement(session -> session.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth.anyRequest().permitAll())
                .build();
    }
}
