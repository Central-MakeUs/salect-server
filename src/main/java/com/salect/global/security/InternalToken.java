package com.salect.global.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;

/** 내부 API 토큰을 비교한다. */
final class InternalToken {

    private InternalToken() {}

    /** 비교에 걸리는 시간으로 토큰을 추측하지 못하게 상수 시간으로 비교한다. 설정한 토큰이 비어 있으면 항상 false다. */
    static boolean matches(String token, String candidate) {
        return !token.isEmpty()
                && candidate != null
                && MessageDigest.isEqual(
                        token.getBytes(StandardCharsets.UTF_8),
                        candidate.getBytes(StandardCharsets.UTF_8));
    }
}
