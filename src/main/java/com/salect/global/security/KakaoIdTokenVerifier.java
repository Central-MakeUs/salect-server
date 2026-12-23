package com.salect.global.security;

import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.stereotype.Component;
import org.springframework.util.StringUtils;

/** 카카오 ID 토큰을 검증한다. 대상 앱은 네이티브 앱 키다. */
@Slf4j
@Component
@EnableConfigurationProperties(KakaoProperties.class)
public class KakaoIdTokenVerifier extends OidcIdTokenVerifier {

    public KakaoIdTokenVerifier(KakaoProperties properties) {
        super("카카오", properties.issuer(), properties.nativeAppKey(), properties.jwkSetUri());
        if (!StringUtils.hasText(properties.nativeAppKey())) {
            log.warn("카카오 앱 키가 없어 카카오 로그인을 모두 거부합니다.");
        }
    }
}
