package com.salect.auth.dto;

import jakarta.validation.constraints.NotBlank;

/** 재발급할 Refresh Token. */
public record RefreshTokenRequest(@NotBlank String refreshToken) {}
