package com.salect.combination.dto;

import com.salect.combination.domain.RecommendationStatus;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** 저장된 예산과 위시리스트로 계산한 추천 조합. */
public record CombinationRecommendationsResponse(
        RecommendationStatus status,
        @Schema(description = "계산한 시각. 이때 유효한 쿠폰을 썼다.") Instant calculatedAt,
        @Schema(nullable = true, description = "저장된 예산(원). 정하지 않았으면 null이다.") Integer budget,
        WishlistAmountResponse wishlist,
        @Schema(
                        nullable = true,
                        description = "담은 상품의 쿠폰 적용가(없으면 판매가) 중 가장 싼 값(원). 담은 상품이 없으면 null이다.")
                Integer cheapestSalePrice,
        @Schema(description = "지금 유효한 행사 쿠폰이 하나라도 있는지. 보유 쿠폰은 세지 않고, 조합에 적용했는지와는 관계없다.")
                boolean isCartCouponAvailable,
        @Schema(description = "추천 조합 3개의 상품이 모두 같은지. RECOMMENDED가 아니면 false다.")
                boolean isSameForAllKinds,
        List<CombinationResponse> combinations) {}
