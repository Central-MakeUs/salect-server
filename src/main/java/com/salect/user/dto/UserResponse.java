package com.salect.user.dto;

import com.salect.auth.domain.SocialProvider;
import com.salect.user.domain.User;
import io.swagger.v3.oas.annotations.media.Schema;

/** 회원 본인의 정보와 설정. */
public record UserResponse(
        @Schema(nullable = true, description = "가입한 소셜 계정의 제공자. 데모 회원은 null이다.")
                SocialProvider provider,
        @Schema(nullable = true, description = "무신사 등급. 선택하지 않았으면 null이다.") Integer musinsaGrade,
        @Schema(nullable = true, description = "예산(원). 정하지 않았으면 null이다.") Integer budget,
        NotificationSettingsResponse notificationSettings) {

    /** 소셜 계정이 없는 회원이면 provider는 null이다. */
    public static UserResponse of(User user, SocialProvider provider) {
        return new UserResponse(
                provider,
                user.getMusinsaGrade(),
                user.getBudget(),
                NotificationSettingsResponse.from(user));
    }
}
