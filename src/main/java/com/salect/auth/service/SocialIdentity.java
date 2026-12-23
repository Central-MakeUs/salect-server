package com.salect.auth.service;

import com.salect.auth.domain.SocialProvider;

/** 소셜 제공자가 정한 사용자 식별자. */
public record SocialIdentity(SocialProvider provider, String providerUserId) {

    // record 기본 toString은 사용자 식별자를 그대로 보여 준다
    @Override
    public String toString() {
        return "SocialIdentity[provider=" + provider + ", providerUserId=***]";
    }
}
