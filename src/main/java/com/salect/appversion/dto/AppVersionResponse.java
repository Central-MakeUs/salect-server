package com.salect.appversion.dto;

import com.salect.appversion.domain.AppVersion;
import io.swagger.v3.oas.annotations.media.Schema;

/** 플랫폼 하나의 앱 버전 안내. 등록된 값이 없으면 모두 null이다. */
public record AppVersionResponse(
        @Schema(
                        nullable = true,
                        description = "이보다 낮은 앱은 꼭 업데이트해야 한다. 등록된 값이 없으면 null이다.",
                        example = "1.9.0")
                String minimumVersion,
        @Schema(
                        nullable = true,
                        description = "이보다 낮은 앱에는 업데이트를 권한다. 등록된 값이 없으면 null이다.",
                        example = "1.10.0")
                String latestVersion,
        @Schema(nullable = true, description = "업데이트할 스토어의 https 주소. 등록된 값이 없으면 null이다.")
                String storeUrl) {

    public static AppVersionResponse from(AppVersion version) {
        return new AppVersionResponse(
                version.getMinimumVersion(), version.getLatestVersion(), version.getStoreUrl());
    }

    public static AppVersionResponse notRegistered() {
        return new AppVersionResponse(null, null, null);
    }
}
