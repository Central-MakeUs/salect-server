package com.salect.global.security;

import org.springframework.boot.context.properties.ConfigurationProperties;

/** 예약 작업용 내부 API를 부를 때 쓰는 토큰. 비어 있으면 어떤 값과도 맞지 않는다. */
@ConfigurationProperties("salect.job")
public record JobTokenProperties(String token) {

    public JobTokenProperties {
        token = token == null ? "" : token.strip();
    }

    public boolean matches(String candidate) {
        return InternalToken.matches(token, candidate);
    }

    // record 기본 toString은 토큰을 그대로 보여 준다
    @Override
    public String toString() {
        return "JobTokenProperties[token=***]";
    }
}
