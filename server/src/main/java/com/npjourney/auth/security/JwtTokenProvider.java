package com.npjourney.auth.security;

import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.stereotype.Component;

/** accessToken 발급. claims 는 sub, guest, iat, exp 뿐이다(만료 = Clock 기준 now + TTL분). */
@Component
@RequiredArgsConstructor
public class JwtTokenProvider {

    private final JwtEncoder jwtEncoder;
    private final JwtProperties jwtProperties;
    private final Clock clock;

    public String issue(String userId, boolean guest) {
        throw new UnsupportedOperationException("not implemented");
    }
}
