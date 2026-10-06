package com.npjourney.auth.security;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import com.npjourney.common.security.CurrentUser;
import com.npjourney.common.security.CurrentUserProvider;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationToken;
import org.springframework.stereotype.Component;

/** SecurityContext 의 JWT(sub, guest)를 CurrentUser 로 바꾼다. DB 는 조회하지 않는다. */
@Component
public class JwtCurrentUserProvider implements CurrentUserProvider {

    @Override
    public CurrentUser require() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (!(authentication instanceof JwtAuthenticationToken jwtAuthentication)) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        Jwt jwt = jwtAuthentication.getToken();
        String userId = jwt.getSubject();
        Object guest = jwt.getClaim(JwtTokenProvider.GUEST_CLAIM);
        if (userId == null || !(guest instanceof Boolean isGuest)) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        return new CurrentUser(userId, isGuest);
    }

    @Override
    public void assertOwner(String ownerUserId) {
        if (!require().userId().equals(ownerUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }
}
