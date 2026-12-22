package com.salect.auth.dto;

import java.time.Instant;

/** 로그인한 앱이 보관할 토큰 한 쌍. */
public record TokenResponse(
        String accessToken,
        Instant accessTokenExpiresAt,
        String refreshToken,
        Instant refreshTokenExpiresAt) {}
