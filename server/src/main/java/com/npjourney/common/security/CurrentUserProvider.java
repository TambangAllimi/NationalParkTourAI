package com.npjourney.common.security;

/**
 * 현재 요청의 사용자를 돌려주는 포트. 인증되지 않았으면 UNAUTHORIZED 예외를 던진다.
 * 다른 슬라이스는 이 인터페이스에만 의존한다.
 */
public interface CurrentUserProvider {

    CurrentUser require();

    /** 리소스 소유자가 현재 사용자가 아니면 FORBIDDEN 예외를 던진다. */
    void assertOwner(String ownerUserId);
}
