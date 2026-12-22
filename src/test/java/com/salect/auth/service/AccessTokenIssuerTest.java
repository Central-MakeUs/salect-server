package com.salect.auth.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.salect.global.security.JwtConfig;
import com.salect.global.security.JwtProperties;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.temporal.ChronoUnit;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.security.oauth2.jwt.BadJwtException;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtDecoder;

class AccessTokenIssuerTest {

    private static final JwtProperties KEY =
            new JwtProperties("test-only-secret-0123456789-abcdefghij");
    private static final JwtProperties OTHER_KEY =
            new JwtProperties("another-secret-0123456789-abcdefghijkl");

    private final JwtConfig jwtConfig = new JwtConfig();
    private final Instant now = Instant.now().truncatedTo(ChronoUnit.SECONDS);

    @Test
    @DisplayName("발급한 토큰에는 회원 번호와 30분 뒤 만료 시각이 담긴다")
    void issue_user_containsSubjectAndThirtyMinuteExpiry() {
        AccessToken token = issuerAt(now).issue(42L);

        Jwt jwt = jwtConfig.jwtDecoder(KEY).decode(token.value());
        assertThat(jwt.getSubject()).isEqualTo("42");
        assertThat(jwt.getExpiresAt()).isEqualTo(now.plus(Duration.ofMinutes(30)));
        assertThat(token.expiresAt()).isEqualTo(now.plus(Duration.ofMinutes(30)));
        assertThat(jwt.getHeaders()).containsEntry("alg", "HS256");
    }

    @Test
    @DisplayName("만료된 토큰은 여유 시간 없이 거부한다")
    void decode_expiredToken_isRejected() {
        AccessToken token = issuerAt(now.minus(Duration.ofMinutes(30))).issue(42L);

        JwtDecoder decoder = jwtConfig.jwtDecoder(KEY);
        assertThatThrownBy(() -> decoder.decode(token.value())).isInstanceOf(BadJwtException.class);
    }

    @Test
    @DisplayName("다른 키로 서명한 토큰은 거부한다")
    void decode_tokenSignedWithOtherKey_isRejected() {
        AccessToken token = issuerAt(now).issue(42L);

        JwtDecoder decoder = jwtConfig.jwtDecoder(OTHER_KEY);
        assertThatThrownBy(() -> decoder.decode(token.value())).isInstanceOf(BadJwtException.class);
    }

    private AccessTokenIssuer issuerAt(Instant instant) {
        return new AccessTokenIssuer(
                jwtConfig.jwtEncoder(KEY), Clock.fixed(instant, ZoneOffset.UTC));
    }
}
