package com.npjourney.common.security;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 임시 구현: X-User-Id 헤더를 사용자로 본다. 헤더만으로 누구든 사칭할 수 있다.
 * 그래서 {@code prod} 프로필에서는 등록하지 않는다. auth 슬라이스가 JWT 기반 구현을 만들지 않았다면
 * 운영 기동이 빈 누락으로 실패하므로 인증 없이 배포되는 일이 없다(안전 실패).
 * auth 슬라이스가 JWT 기반 CurrentUserProvider 를 등록할 때 이 클래스를 삭제한다(통합 요청).
 */
@Component
@Profile("!prod")
public class StubCurrentUserProvider implements CurrentUserProvider {

    static final String HEADER = "X-User-Id";

    @Override
    public CurrentUser require() {
        if (!(RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes)) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        HttpServletRequest request = attributes.getRequest();
        String userId = request.getHeader(HEADER);
        if (userId == null || userId.isBlank()) {
            throw new BusinessException(ErrorCode.UNAUTHORIZED);
        }
        return new CurrentUser(userId, true);
    }

    @Override
    public void assertOwner(String ownerUserId) {
        if (!require().userId().equals(ownerUserId)) {
            throw new BusinessException(ErrorCode.FORBIDDEN);
        }
    }
}
