package com.salect.user.dto;

import com.salect.global.common.json.StrictIntegerDeserializer;
import com.salect.user.domain.User;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotNull;
import tools.jackson.databind.annotation.JsonDeserialize;

/** 새 예산(원). 비울 수 없다. */
public record BudgetUpdateRequest(
        @JsonDeserialize(using = StrictIntegerDeserializer.class)
                @NotNull
                @Min(1)
                @Max(User.MAX_BUDGET)
                Integer budget) {}
