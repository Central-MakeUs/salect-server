package com.salect.appversion.service;

import com.salect.appversion.domain.AppPlatform;
import com.salect.appversion.dto.AdminAppVersionRequest;
import com.salect.appversion.dto.AppVersionResponse;
import com.salect.appversion.repository.AppVersionRepository;
import java.time.Clock;
import lombok.RequiredArgsConstructor;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/** 플랫폼마다 하나인 앱 버전 안내를 주고, 운영진이 보낸 값으로 바꾼다. */
@Service
@RequiredArgsConstructor
@Transactional(readOnly = true)
public class AppVersionService {

    private final AppVersionRepository appVersionRepository;
    private final Clock clock;

    public AppVersionResponse getAppVersion(AppPlatform platform) {
        return appVersionRepository
                .findByPlatform(platform)
                .map(AppVersionResponse::from)
                .orElseGet(AppVersionResponse::notRegistered);
    }

    /** 저장된 값을 준다. */
    @Transactional
    public AppVersionResponse register(AppPlatform platform, AdminAppVersionRequest request) {
        appVersionRepository.upsert(
                platform.name(),
                request.minimumVersion(),
                request.latestVersion(),
                request.storeUrl(),
                clock.instant());
        return getAppVersion(platform);
    }
}
