package com.salect.user.dto;

import com.salect.global.common.json.StrictBooleanDeserializer;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.annotation.JsonDeserialize;

/** 새 알림 설정. benefit만 생략할 수 있고, 없거나 null이면 그대로 둔다. */
public record NotificationSettingsUpdateRequest(
        @JsonDeserialize(using = StrictBooleanDeserializer.class) @NotNull Boolean recombination,
        @JsonDeserialize(using = StrictBooleanDeserializer.class) @NotNull Boolean couponDeadline,
        @JsonDeserialize(using = StrictBooleanDeserializer.class)
                @Schema(nullable = true, description = "혜택 알림(광고) 수신에 동의하는지. 없거나 null이면 바꾸지 않는다.")
                Boolean benefit) {}
