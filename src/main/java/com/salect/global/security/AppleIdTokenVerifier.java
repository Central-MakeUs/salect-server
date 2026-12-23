package com.salect.global.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 애플 ID 토큰(identityToken)을 검증한다. 대상 앱은 Bundle ID다. */
@Slf4j
@Component
@EnableConfigurationProperties(AppleProperties.class)
public class AppleIdTokenVerifier extends OidcIdTokenVerifier {

    public AppleIdTokenVerifier(AppleProperties properties) {
        super("애플", properties.issuer(), properties.bundleId(), properties.jwkSetUri());
        if (!StringUtils.hasText(properties.bundleId())) {
            log.warn("애플 Bundle ID가 없어 애플 로그인을 모두 거부합니다.");
        }
    }
}
