package com.salect.auth.dto;

import com.salect.global.common.validation.Fid;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotBlank;

/** 로그아웃할 Refresh Token과, 알림을 그만 받을 이 기기(fid). fid는 없을 수 있다. */
public record LogoutRequest(
        @NotBlank String refreshToken,
        @Schema(
                        nullable = true,
                        description = "이 기기의 Firebase 설치 ID(FID). 보내면 이 기기의 알림 등록도 지운다. 없어도 된다.")
                @Fid
                String fid) {

    // record 기본 toString은 토큰과 fid를 그대로 보여 준다
    @Override
    public String toString() {
        return "LogoutRequest[refreshToken=***, fid=***]";
    }
}
