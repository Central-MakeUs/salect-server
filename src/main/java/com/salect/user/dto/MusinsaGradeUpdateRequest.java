package com.salect.user.dto;

import com.salect.global.common.json.StrictIntegerDeserializer;
import com.salect.user.domain.User;
import io.swagger.v3.oas.annotations.media.Schema;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import tools.jackson.databind.annotation.JsonDeserialize;

/** 새 무신사 등급. null이면 선택하지 않은 상태로 되돌린다. */
public record MusinsaGradeUpdateRequest(
        @JsonDeserialize(using = StrictIntegerDeserializer.class)
                @Schema(nullable = true)
                @Min(1)
                @Max(User.MAX_MUSINSA_GRADE)
                Integer musinsaGrade) {}
