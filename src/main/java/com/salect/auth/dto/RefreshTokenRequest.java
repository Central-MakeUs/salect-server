package com.salect.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** 재발급하거나 로그아웃할 Refresh Token. */
public record RefreshTokenRequest(@NotBlank String refreshToken) {}
