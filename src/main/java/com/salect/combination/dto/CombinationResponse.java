package com.salect.combination.dto;

import com.salect.combination.domain.CombinationKind;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 추천 조합 하나와 그 금액. */
public record CombinationResponse(
        CombinationKind kind,
        @Schema(description = "예상 결제 금액(원). 상품 합계에서 쿠폰 할인을 뺀 값이다.") long paymentAmount,
        @Schema(description = "아낀 금액(원).") long savedAmount,
        @Schema(description = "남는 예산(원). 예산을 넘으면 음수다.") long remainingBudget,
        @Schema(nullable = true, description = "적용한 장바구니 쿠폰. 쓰지 않았으면 null이다.")
                AppliedCartCouponResponse cartCoupon,
        List<CombinationItemResponse> items) {}
