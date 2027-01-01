package com.salect.appversion.controller;

import com.salect.appversion.domain.AppPlatform;
import com.salect.appversion.dto.AppVersionResponse;
import com.salect.global.error.ErrorCode;
import com.salect.global.swagger.ApiErrorCodes;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.security.SecurityRequirements;
import io.swagger.v3.oas.annotations.tags.Tag;

/** 앱 버전 안내 API 문서. */
@Tag(name = "AppVersion", description = "앱 업데이트 안내")
public interface AppVersionApiDocs {

    @Operation(
            summary = "앱 버전 안내 조회",
            description =
                    """
                    업데이트를 안내할지 정할 때 쓰는 값을 준다. 로그인하지 않아도 부를 수 있고, 비교는 앱이 한다.

                    - 앱 버전이 minimumVersion보다 낮으면 꼭 업데이트해야 한다. 업데이트하기만 보여 준다.
                    - 앱 버전이 minimumVersion 이상이고 latestVersion보다 낮으면 업데이트를 권한다. 나중에 할 수도 있다.
                    - 앱 버전이 latestVersion 이상이면 아무것도 띄우지 않는다.

                    버전은 1.2.3처럼 숫자 세 개이고, 앞에서부터 하나씩 숫자로 비교한다. 1.10.0은 1.9.0보다 높다.
                    업데이트하기를 누르면 storeUrl을 연다.

                    등록된 값이 없으면 200이고 세 값이 모두 null이다. null이거나 조회에 실패하면 안내 없이 앱을 그대로 연다.""")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE})
    @SecurityRequirements
    AppVersionResponse getAppVersion(AppPlatform platform);
}
