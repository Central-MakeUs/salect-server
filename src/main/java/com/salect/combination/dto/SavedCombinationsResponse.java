package com.salect.combination.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** 회원이 저장한 조합 전체. */
public record SavedCombinationsResponse(
        @Schema(description = "계산한 시각. 이때 유효한 쿠폰을 썼다.") Instant calculatedAt,
        @Schema(description = "저장할 수 있는 최대 개수.") int maxCount,
        List<SavedCombinationResponse> combinations) {}
