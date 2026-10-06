package com.npjourney.auth.security;

import com.npjourney.common.security.CurrentUser;
import com.npjourney.common.security.CurrentUserProvider;

/**
 * SecurityContext 의 JWT(sub, guest)를 CurrentUser 로 바꾼다. DB 는 조회하지 않는다.
 * A-1 에서는 @Component 를 붙이지 않는다(StubCurrentUserProvider 와 빈이 둘이 되는 것을 막는다).
 * A-2 에서 Stub 삭제와 함께 등록한다.
 */
public class JwtCurrentUserProvider implements CurrentUserProvider {

    @Override
    public CurrentUser require() {
        throw new UnsupportedOperationException("not implemented");
    }

    @Override
    public void assertOwner(String ownerUserId) {
        throw new UnsupportedOperationException("not implemented");
    }
}
