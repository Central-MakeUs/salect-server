package com.salect.user.dto;

import com.salect.user.domain.User;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** 회원의 알림 설정. 회원의 모든 기기에 똑같이 적용된다. */
public record NotificationSettingsResponse(
        @Schema(description = "재조합 알림을 받는지") boolean recombination,
        @Schema(description = "쿠폰 마감 알림을 받는지") boolean couponDeadline,
        @Schema(description = "혜택 알림(광고) 수신에 동의했는지. false면 다른 두 값이 true여도 알림을 보내지 않는다.")
                boolean benefit,
        @Schema(nullable = true, description = "혜택 알림에 마지막으로 동의하거나 철회한 시각. 바꾼 적이 없으면 null이다.")
                Instant benefitChangedAt) {

    public static NotificationSettingsResponse from(User user) {
        return new NotificationSettingsResponse(
                user.isRecombinationNotificationEnabled(),
                user.isCouponDeadlineNotificationEnabled(),
                user.isBenefitNotificationAgreed(),
                user.getBenefitNotificationChangedAt());
    }
}
