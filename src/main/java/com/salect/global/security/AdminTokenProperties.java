package com.salect.global.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 운영진용 내부 API를 부를 때 쓰는 토큰. 비어 있으면 어떤 값과도 맞지 않는다. */
@ConfigurationProperties("salect.admin")
public record AdminTokenProperties(String token) {

    public AdminTokenProperties {
        token = token == null ? "" : token.strip();
    }

    public boolean matches(String candidate) {
        return InternalToken.matches(token, candidate);
    }

    // record 기본 toString은 토큰을 그대로 보여 준다
    @Override
    public String toString() {
        return "AdminTokenProperties[token=***]";
    }
}
