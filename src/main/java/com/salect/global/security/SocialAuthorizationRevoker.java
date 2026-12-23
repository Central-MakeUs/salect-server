package com.salect.global.security;

/** 회원이 다시 인증해 받은 인가 코드로, 소셜 로그인 제공자와의 연결을 끊는다. 코드가 1회용이라 나중에 다시 시도할 수 없다. */
public interface SocialAuthorizationRevoker {

    /**
     * 코드가 이 사용자의 것일 때만 연결을 끊는다. 코드는 없을 수 있다(null). 외부를 부르므로 트랜잭션 밖에서 부른다.
     *
     * @return 연결이 끊긴 것을 확인했으면 true. 실패하면 예외를 던지지 않고 경고 로그를 남긴 뒤 false
     */
    boolean revoke(String providerUserId, String authorizationCode);
}
