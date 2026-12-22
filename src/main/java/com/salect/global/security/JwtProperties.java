package com.salect.global.security;

import java.nio.charset.StandardCharsets;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** Access Token 서명 키 설정. 키가 없거나 HS256에 짧으면 서버가 뜨지 않는다. */
@ConfigurationProperties("salect.jwt")
public record JwtProperties(String secret) {

    private static final int MIN_SECRET_BYTES = 32;

    // @Size 같은 검증 어노테이션은 실패 로그에 값을 그대로 찍으므로 직접 검사한다
    public JwtProperties {
        if (secret == null || secret.getBytes(StandardCharsets.UTF_8).length < MIN_SECRET_BYTES) {
            throw new IllegalStateException(
                    "JWT 서명 키(JWT_SECRET)는 " + MIN_SECRET_BYTES + "바이트 이상이어야 합니다.");
        }
    }
}
