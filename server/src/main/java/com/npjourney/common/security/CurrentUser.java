package com.npjourney.common.security;

/** 요청을 보낸 사용자. 실제 구현은 auth 슬라이스(JWT)가 제공한다. */
public record CurrentUser(String userId, boolean guest) {
}
