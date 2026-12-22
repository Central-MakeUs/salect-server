package com.salect.global.security;

import java.net.URI;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 카카오 연결 끊기 설정. */
@ConfigurationProperties("salect.kakao.unlink")
public record KakaoUnlinkProperties(String adminKey, URI uri) {

    public KakaoUnlinkProperties {
        adminKey = adminKey == null ? "" : adminKey.strip();
    }

    // record 기본 toString은 어드민 키를 그대로 보여 준다
    @Override
    public String toString() {
        return "KakaoUnlinkProperties[adminKey=***, uri=" + uri + "]";
    }
}
