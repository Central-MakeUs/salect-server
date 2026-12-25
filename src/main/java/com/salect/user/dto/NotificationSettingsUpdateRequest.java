package com.salect.user.dto;

import com.salect.global.common.json.StrictBooleanDeserializer;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.annotation.JsonDeserialize;

/** 새 알림 설정. 두 값을 모두 보내야 한다. */
public record NotificationSettingsUpdateRequest(
        @JsonDeserialize(using = StrictBooleanDeserializer.class) @NotNull Boolean recombination,
        @JsonDeserialize(using = StrictBooleanDeserializer.class) @NotNull
                Boolean couponDeadline) {}
