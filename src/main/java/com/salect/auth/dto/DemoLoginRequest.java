package com.salect.auth.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/** 심사용 데모 계정의 아이디와 비밀번호. */
public record DemoLoginRequest(
        @NotBlank @Size(max = MAX_LENGTH) String loginId,
        @NotBlank @Size(max = MAX_LENGTH) String password) {

    public static final int MAX_LENGTH = 100;

    // record 기본 toString은 비밀번호를 그대로 보여 준다
    @Override
    public String toString() {
        return "DemoLoginRequest[loginId=%s, password=***]".formatted(loginId);
    }
}
