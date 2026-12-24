package com.salect.user.dto;

import com.salect.user.domain.User;
import io.swagger.v3.oas.annotations.media.Schema;

/** 회원의 알림 설정. 회원의 모든 기기에 똑같이 적용된다. */
public record NotificationSettingsResponse(
        @Schema(description = "재조합 알림을 받는지") boolean recombination,
        @Schema(description = "쿠폰 마감 알림을 받는지") boolean couponDeadline) {

    public static NotificationSettingsResponse from(User user) {
        return new NotificationSettingsResponse(
                user.isRecombinationNotificationEnabled(),
                user.isCouponDeadlineNotificationEnabled());
    }
}
