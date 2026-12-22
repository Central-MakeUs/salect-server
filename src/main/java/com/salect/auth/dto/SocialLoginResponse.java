package com.salect.auth.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 기존 회원이면 tokens만, 신규면 signupToken만 채워진다. */
public record SocialLoginResponse(
        LoginStatus status,
        @Schema(nullable = true) String signupToken,
        @Schema(nullable = true) TokenResponse tokens) {

    public static SocialLoginResponse loggedIn(TokenResponse tokens) {
        return new SocialLoginResponse(LoginStatus.LOGGED_IN, null, tokens);
    }

    public static SocialLoginResponse signupRequired(String signupToken) {
        return new SocialLoginResponse(LoginStatus.SIGNUP_REQUIRED, signupToken, null);
    }
}
