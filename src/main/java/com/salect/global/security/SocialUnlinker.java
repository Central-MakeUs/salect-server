package com.salect.global.security;

/** 소셜 로그인 제공자에게 우리 앱과 사용자의 연결을 끊어 달라고 요청한다. */
public interface SocialUnlinker {

    /** 연결이 끊긴 것을 확인했으면 true. 실패해도 예외를 던지지 않는다. 외부를 부르므로 트랜잭션 밖에서 부른다. */
    boolean unlink(String providerUserId);
}
