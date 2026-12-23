package com.salect.user.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 탈퇴 결과. 탈퇴 자체는 이 값과 관계없이 끝난 상태다. */
public record WithdrawalResponse(
        @Schema(
                        description =
                                "애플 연결을 끊지 못했으면 true. 앱은 iPhone 설정의 'Apple로 로그인' 목록에서 직접 해제하도록"
                                        + " 안내한다. 카카오 회원과 이미 탈퇴한 회원은 항상 false다.")
                boolean isAppleUnlinkFailed) {}
