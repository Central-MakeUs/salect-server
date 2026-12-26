package com.salect.combination.dto;

import com.salect.combination.domain.RecommendationStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** 보낸 상품과 예시 상품으로 계산한 예시 조합. */
public record SampleCombinationsResponse(
        RecommendationStatus status,
        @Schema(description = "계산한 시각. 이때 유효한 쿠폰을 썼다.") Instant calculatedAt,
        @Schema(description = "계산에 쓴 예산(원). 서버가 정한 값이다.") int budget,
        @Schema(description = "지금 유효한 행사 쿠폰이 하나라도 있는지. 조합에 적용했는지와는 관계없다.")
                boolean isCartCouponAvailable,
        @Schema(description = "예시 조합 3개의 상품이 모두 같은지. RECOMMENDED가 아니면 false다.")
                boolean isSameForAllKinds,
        List<SampleCombinationResponse> combinations) {}
