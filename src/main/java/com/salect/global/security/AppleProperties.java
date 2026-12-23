package com.salect.global.security;

import java.net.URL;
import org.springframework.boot.context.properties.ConfigurationProperties;

/** 애플 ID 토큰 검증 설정. */
@ConfigurationProperties("salect.apple")
public record AppleProperties(String bundleId, String issuer, URL jwkSetUri) {

    public AppleProperties {
        bundleId = bundleId == null ? "" : bundleId.strip();
    }
}
