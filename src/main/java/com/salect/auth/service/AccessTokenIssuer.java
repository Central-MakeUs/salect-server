package com.salect.auth.service;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jose.jws.MacAlgorithm;
import org.springframework.security.oauth2.jwt.JwsHeader;
import org.springframework.security.oauth2.jwt.JwtClaimsSet;
import org.springframework.security.oauth2.jwt.JwtEncoder;
import org.springframework.security.oauth2.jwt.JwtEncoderParameters;
import org.springframework.stereotype.Component;

/** 회원 번호를 담은 Access Token(JWT)을 발급한다. */
@Component
@RequiredArgsConstructor
public class AccessTokenIssuer {

    private static final Duration TIME_TO_LIVE = Duration.ofMinutes(30);

    private final JwtEncoder jwtEncoder;
    private final Clock clock;

    public AccessToken issue(Long userId) {
        Instant now = clock.instant();
        Instant expiresAt = now.plus(TIME_TO_LIVE);
        JwtClaimsSet claims =
                JwtClaimsSet.builder()
                        .subject(userId.toString())
                        .issuedAt(now)
                        .expiresAt(expiresAt)
                        .build();
        JwsHeader header = JwsHeader.with(MacAlgorithm.HS256).build();
        String value = jwtEncoder.encode(JwtEncoderParameters.from(header, claims)).getTokenValue();
        return new AccessToken(value, expiresAt);
    }
}
