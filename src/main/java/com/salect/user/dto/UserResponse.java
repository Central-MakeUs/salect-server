package com.salect.user.dto;

import com.salect.auth.domain.SocialProvider;
import com.salect.user.domain.User;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** 회원 본인의 정보와 설정. */
public record UserResponse(
        @Schema(nullable = true, description = "가입한 소셜 계정의 제공자. 데모 회원은 null이다.")
                SocialProvider provider,
        @Schema(nullable = true, description = "가입할 때 받은 이름. 받지 못했으면 null이다.") String name,
        @Schema(nullable = true, description = "무신사 등급. 선택하지 않았으면 null이다.") Integer musinsaGrade,
        @Schema(nullable = true, description = "예산(원). 정하지 않았으면 null이다.") Integer budget,
        @Schema(
                        nullable = true,
                        description = "예산을 마지막으로 바꾼 시각. 예산이 null이거나 언제 바꿨는지 모르는 옛 예산이면 null이다.")
                Instant budgetUpdatedAt,
        NotificationSettingsResponse notificationSettings) {

    /** 소셜 계정이 없는 회원이면 provider는 null이다. */
    public static UserResponse of(User user, SocialProvider provider) {
        return new UserResponse(
                provider,
                user.getName(),
                user.getMusinsaGrade(),
                user.getBudget(),
                user.getBudgetUpdatedAt(),
                NotificationSettingsResponse.from(user));
    }

    // record 기본 toString은 이름을 그대로 보여 준다
    @Override
    public String toString() {
        return ("UserResponse[provider=%s, name=***, musinsaGrade=%s, budget=%s, budgetUpdatedAt=%s,"
                        + " notificationSettings=%s]")
                .formatted(provider, musinsaGrade, budget, budgetUpdatedAt, notificationSettings);
    }
}
