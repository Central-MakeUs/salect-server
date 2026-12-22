package com.salect.global.security;

import java.time.Instant;
import org.springframework.security.core.AuthenticationException;
import org.springframework.security.oauth2.core.OAuth2Error;
import org.springframework.security.oauth2.core.OAuth2TokenValidator;
import org.springframework.security.oauth2.core.OAuth2TokenValidatorResult;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.security.oauth2.jwt.JwtValidationException;

/** Access Token의 만료를 검사하고, 그 실패를 다른 인증 실패와 구분한다. 앱은 만료일 때만 재발급을 시도한다. */
class AccessTokenExpiryValidator implements OAuth2TokenValidator<Jwt> {

    private static final String EXPIRED = "access_token_expired";

    @Override
    public OAuth2TokenValidatorResult validate(Jwt jwt) {
        Instant expiresAt = jwt.getExpiresAt();
        if (expiresAt == null || !Instant.now().isBefore(expiresAt)) {
            return OAuth2TokenValidatorResult.failure(new OAuth2Error(EXPIRED));
        }
        return OAuth2TokenValidatorResult.success();
    }

    static boolean isExpired(AuthenticationException exception) {
        return exception.getCause() instanceof JwtValidationException validation
                && validation.getErrors().stream()
                        .anyMatch(error -> EXPIRED.equals(error.getErrorCode()));
    }
}
