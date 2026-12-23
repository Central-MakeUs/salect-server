package com.salect.global.security;

import com.nimbusds.jose.KeySourceException;
import com.nimbusds.jose.jwk.JWK;
import com.nimbusds.jose.jwk.JWKMatcher;
import com.nimbusds.jose.jwk.JWKSelector;
import com.nimbusds.jose.jwk.JWKSet;
import com.nimbusds.jose.jwk.source.JWKSource;
import com.nimbusds.jose.jwk.source.JWKSourceBuilder;
import com.nimbusds.jose.proc.SecurityContext;
import com.nimbusds.jose.util.DefaultResourceRetriever;
import com.salect.global.error.BusinessException;
import com.salect.global.error.ErrorCode;
import java.net.URL;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.List;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.security.oauth2.core.DelegatingOAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.jose.jws.SignatureAlgorithm;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtAudienceValidator;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.security.oauth2.jwt.JwtException;
import org.springframework.security.oauth2.jwt.JwtIssuerValidator;
import org.springframework.security.oauth2.jwt.JwtTimestampValidator;
import org.springframework.security.oauth2.jwt.NimbusJwtDecoder;
import org.springframework.util.StringUtils;

/**
 * 소셜 제공자의 ID 토큰(OpenID Connect)을 제공자 공개 키로 검증한다. 서명은 RS256만 받는다.
 *
 * <p>대상 앱(audience)이 설정되지 않았으면 어느 앱에 발급된 토큰인지 확인할 수 없으므로 모두 거부한다.
 */
abstract class OidcIdTokenVerifier implements SocialIdTokenVerifier {

    private static final int CONNECT_TIMEOUT_MILLIS = 2_000;
    private static final int READ_TIMEOUT_MILLIS = 2_000;

    private static final JWKSelector ALL_KEYS = new JWKSelector(new JWKMatcher.Builder().build());

    private final Logger log = LoggerFactory.getLogger(getClass());
    private final String providerName;
    private final boolean configured;
    private final JwtDecoder jwtDecoder;

    /** providerName은 로그에만 쓴다. */
    protected OidcIdTokenVerifier(
            String providerName, String issuer, String audience, URL jwkSetUri) {
        this.providerName = providerName;
        this.configured = StringUtils.hasText(audience);
        this.jwtDecoder = jwtDecoder(issuer, audience, jwkSetUri);
    }

    @Override
    public String verify(String idToken, String nonce) {
        if (!configured) {
            throw new BusinessException(ErrorCode.INVALID_SOCIAL_TOKEN);
        }
        Jwt jwt = decode(idToken);
        if (!hasNonce(jwt, nonce) || !StringUtils.hasText(jwt.getSubject())) {
            throw new BusinessException(ErrorCode.INVALID_SOCIAL_TOKEN);
        }
        return jwt.getSubject();
    }

    private Jwt decode(String idToken) {
        try {
            return jwtDecoder.decode(idToken);
        } catch (JwtException e) {
            // 공개 키를 못 가져온 것은 토큰 잘못이 아니므로 앱이 다시 시도하게 구분한다
            if (e.getCause() instanceof KeySourceException) {
                log.warn(
                        "{} 공개 키 조회 실패: {}", providerName, e.getCause().getClass().getSimpleName());
                throw new BusinessException(ErrorCode.SOCIAL_KEY_UNAVAILABLE);
            }
            throw new BusinessException(ErrorCode.INVALID_SOCIAL_TOKEN);
        }
    }

    private static boolean hasNonce(Jwt jwt, String nonce) {
        String tokenNonce = jwt.getClaimAsString("nonce");
        return StringUtils.hasText(tokenNonce)
                && MessageDigest.isEqual(
                        tokenNonce.getBytes(StandardCharsets.UTF_8),
                        nonce.getBytes(StandardCharsets.UTF_8));
    }

    private JwtDecoder jwtDecoder(String issuer, String audience, URL jwkSetUri) {
        NimbusJwtDecoder decoder =
                NimbusJwtDecoder.withJwkSource(rejectingUnknownKeyId(jwkSource(jwkSetUri)))
                        .jwsAlgorithm(SignatureAlgorithm.RS256)
                        .build();
        decoder.setJwtValidator(validator(issuer, audience));
        return decoder;
    }

    // 기본값으로 키를 5분 캐시하고, 모르는 key id가 와도 다시 가져오는 횟수를 제한한다
    private static JWKSource<SecurityContext> jwkSource(URL jwkSetUri) {
        return JWKSourceBuilder.create(
                        jwkSetUri,
                        new DefaultResourceRetriever(
                                CONNECT_TIMEOUT_MILLIS,
                                READ_TIMEOUT_MILLIS,
                                JWKSourceBuilder.DEFAULT_HTTP_SIZE_LIMIT))
                .build();
    }

    /**
     * 공개 키를 가지고 있으면, 모르는 key id 때문에 다시 가져오다 실패해도(횟수 제한 포함) 조회 장애가 아니라 "맞는 키 없음"으로 본다. 가진 키가 없어서 난
     * 실패는 그대로 던진다.
     */
    private JWKSource<SecurityContext> rejectingUnknownKeyId(JWKSource<SecurityContext> source) {
        return (selector, context) -> {
            List<JWK> heldKeys = source.get(ALL_KEYS, context);
            List<JWK> matched = selector.select(new JWKSet(heldKeys));
            if (!matched.isEmpty()) {
                return matched;
            }
            try {
                return source.get(selector, context);
            } catch (KeySourceException e) {
                log.warn(
                        "모르는 key id로 {} 공개 키 재조회 실패: {}",
                        providerName,
                        e.getClass().getSimpleName());
                return List.of();
            }
        };
    }

    private static OAuth2TokenValidator<Jwt> validator(String issuer, String audience) {
        JwtTimestampValidator timestamps = new JwtTimestampValidator();
        timestamps.setAllowEmptyExpiryClaim(false);
        return new DelegatingOAuth2TokenValidator<>(
                timestamps, new JwtIssuerValidator(issuer), new JwtAudienceValidator(audience));
    }
}
