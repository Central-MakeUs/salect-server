package com.salect.purchase.dto;

import com.salect.global.common.json.StrictBooleanDeserializer;
import com.salect.purchase.domain.PurchaseAnswer;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.AssertTrue;
import tools.jackson.databind.annotation.JsonDeserialize;

/** 답이나 다시 보지 않기 중 하나. */
@SingleUpdate
public record PurchaseUpdateRequest(
        @JsonDeserialize(using = StrictAnswerDeserializer.class)
                @Schema(
                        nullable = true,
                        description = "조합대로 샀으면(샀어요) AS_PLANNED, 다르게 샀으면(다르게 샀어요) DIFFERENT.")
                PurchaseAnswer answer,
        @JsonDeserialize(using = StrictBooleanDeserializer.class)
                @Schema(nullable = true, description = "다시 보지 않기. true만 보낼 수 있다.")
                @AssertTrue
                Boolean isPromptHidden) {}
