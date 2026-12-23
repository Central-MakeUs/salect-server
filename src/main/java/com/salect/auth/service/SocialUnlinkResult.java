package com.salect.auth.service;

import java.util.List;

/** 소셜 연결 끊기 결과. 애플은 나중에 다시 시도할 수 없어 retryTargets에 넣지 않고 실패 여부만 알린다. */
public record SocialUnlinkResult(List<SocialIdentity> retryTargets, boolean isAppleUnlinkFailed) {}
