package com.salect.appversion.controller;

import com.salect.appversion.domain.AppPlatform;
import com.salect.appversion.dto.AppVersionResponse;
import com.salect.appversion.service.AppVersionService;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequiredArgsConstructor
public class AppVersionController implements AppVersionApiDocs {

    private final AppVersionService appVersionService;

    @Override
    @GetMapping("/api/v1/app-versions/{platform}")
    public AppVersionResponse getAppVersion(@PathVariable AppPlatform platform) {
        return appVersionService.getAppVersion(platform);
    }
}
