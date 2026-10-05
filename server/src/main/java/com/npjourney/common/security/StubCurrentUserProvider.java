package com.npjourney.common.security;

import com.npjourney.common.exception.BusinessException;
import com.npjourney.common.exception.ErrorCode;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * 임시 구현: X-User-Id 헤더를 사용자로 본다. 운영에서 쓰면 안 된다.
 * auth 슬라이스가 JWT 기반 CurrentUserProvider 를 등록할 때 이 클래스를 삭제한다(통합 요청).
 */
@Component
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
