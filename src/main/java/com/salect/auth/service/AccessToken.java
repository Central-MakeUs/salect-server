package com.salect.auth.service;

import java.time.Instant;

/** 발급된 Access Token과 만료 시각. */
public record AccessToken(String value, Instant expiresAt) {}
