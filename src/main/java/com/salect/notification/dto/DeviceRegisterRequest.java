package com.salect.notification.dto;

import com.salect.global.common.validation.Fid;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;

/** 알림을 받을 기기. */
public record DeviceRegisterRequest(
        @Schema(description = "Firebase 설치 ID(FID). 영문, 숫자, -, _로 된 1~200자다.") @NotNull @Fid
                String fid) {

    // record 기본 toString은 fid를 그대로 보여 준다
    @Override
    public String toString() {
        return "DeviceRegisterRequest[fid=***]";
    }
}
