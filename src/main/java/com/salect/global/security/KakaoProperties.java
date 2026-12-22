package com.salect.global.security;

import java.net.URL;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 카카오 ID 토큰 검증 설정. */
@ConfigurationProperties("salect.kakao")
public record KakaoProperties(String nativeAppKey, String issuer, URL jwkSetUri) {

    public KakaoProperties {
        nativeAppKey = nativeAppKey == null ? "" : nativeAppKey.strip();
    }
}
