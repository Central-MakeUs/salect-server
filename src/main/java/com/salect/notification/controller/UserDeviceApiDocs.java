package com.salect.notification.controller;

import com.salect.global.error.ErrorCode;
import com.salect.global.swagger.ApiErrorCodes;
import com.salect.notification.dto.DeviceRegisterRequest;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;

/** 알림 받을 기기 API 문서. */
@Tag(name = "Device", description = "알림 받을 기기")
public interface UserDeviceApiDocs {

    @Operation(
            summary = "알림 받을 기기 등록",
            description =
                    """
                    fid는 이 앱 설치의 Firebase 설치 ID(FID)다. FCM 토큰이 아니다. 앱을 켤 때마다 보내도 된다.
                    다른 회원에게 등록된 기기면 지금 회원으로 옮긴다.
                    한 회원이 10대까지 쓸 수 있고, 넘으면 가장 오래전에 등록하거나 다시 등록한 기기부터 지운다.
                    해제하려면 로그아웃할 때 fid를 함께 보낸다.""")
    @ApiErrorCodes({ErrorCode.INVALID_INPUT_VALUE})
    void registerDevice(Long userId, DeviceRegisterRequest request);
}
