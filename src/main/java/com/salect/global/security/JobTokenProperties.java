package com.salect.global.security;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 내부 작업 API를 부를 때 쓰는 토큰. 비어 있으면 어떤 값과도 맞지 않는다. */
@ConfigurationProperties("salect.job")
public record JobTokenProperties(String token) {

    public JobTokenProperties {
        token = token == null ? "" : token.strip();
    }

    /** 비교에 걸리는 시간으로 토큰을 추측하지 못하게 상수 시간으로 비교한다. */
    public boolean matches(String candidate) {
        return !token.isEmpty()
                && candidate != null
                && MessageDigest.isEqual(
                        token.getBytes(StandardCharsets.UTF_8),
                        candidate.getBytes(StandardCharsets.UTF_8));
    }

    // record 기본 toString은 토큰을 그대로 보여 준다
    @Override
    public String toString() {
        return "JobTokenProperties[token=***]";
    }
}
