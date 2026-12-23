package com.salect.auth.dto;

import com.salect.auth.domain.SocialProvider;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;

/** 소셜 SDK로 받은 ID 토큰과, 그 토큰을 요청할 때 쓴 nonce. */
public record SocialLoginRequest(
        @NotNull SocialProvider provider, @NotBlank String idToken, @NotBlank String nonce) {

    // record 기본 toString은 ID 토큰을 그대로 보여 준다
    @Override
    public String toString() {
        return "SocialLoginRequest[provider=" + provider + ", idToken=***, nonce=***]";
    }
}
