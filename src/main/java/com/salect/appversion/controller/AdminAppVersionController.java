package com.salect.appversion.controller;

import com.salect.appversion.domain.AppPlatform;
import com.salect.appversion.dto.AdminAppVersionRequest;
import com.salect.appversion.dto.AppVersionResponse;
import com.salect.appversion.service.AppVersionService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RestController;

/** 운영진이 부르는 내부 API. 앱용이 아니라 Swagger 문서(ApiDocs)를 두지 않는다. */
@RestController
@RequiredArgsConstructor
public class AdminAppVersionController {

    private final AppVersionService appVersionService;

    @PutMapping("/internal/admin/app-versions/{platform}")
    public AppVersionResponse registerAppVersion(
            @PathVariable AppPlatform platform,
            @RequestBody @Valid AdminAppVersionRequest request) {
        return appVersionService.register(platform, request);
    }
}
