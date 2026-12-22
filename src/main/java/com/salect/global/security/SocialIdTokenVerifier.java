package com.salect.global.security;

/** 소셜 로그인 제공자가 발급한 ID 토큰을 검증한다. */
public interface SocialIdTokenVerifier {

    /**
     * 토큰이 우리 앱에, 이 nonce로 발급된 것인지 확인하고 제공자가 정한 사용자 식별자를 돌려준다. 외부에서 공개 키를 가져올 수 있으므로 트랜잭션 밖에서 부른다.
     */
    String verify(String idToken, String nonce);
}
