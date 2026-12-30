package com.salect.combination.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** 회원이 고른 상품들의 예상 금액. */
public record CombinationPreviewResponse(
        @Schema(description = "계산한 시각. 이때 유효한 쿠폰을 썼다.") Instant calculatedAt,
        @Schema(nullable = true, description = "저장된 예산(원). 정하지 않았으면 null이다.") Integer budget,
        @Schema(description = "예상 결제 금액(원). items의 expectedPrice를 더한 값과 같다.") long paymentAmount,
        @Schema(description = "아낀 금액(원). 판매가 합계에서 예상 결제 금액을 뺀 값이다.") long savedAmount,
        @Schema(nullable = true, description = "남는 예산(원). 예산을 넘으면 음수, 예산이 없으면 null이다.")
                Long remainingBudget,
        @Schema(description = "상품 쿠폰으로 아낀 금액(원).") long productCouponDiscountAmount,
        @Schema(description = "등급 할인으로 아낀 금액(원).") long gradeDiscountAmount,
        @Schema(description = "주문 쿠폰(cartCoupon)으로 아낀 금액(원).") long cartCouponDiscountAmount,
        @Schema(description = "지금 유효한 행사 쿠폰이 하나라도 있는지. 보유 쿠폰은 세지 않고, 조합에 적용했는지와는 관계없다.")
                boolean isCartCouponAvailable,
        @Schema(nullable = true, description = "적용한 주문 쿠폰(행사 쿠폰이나 보유 쿠폰). 쓰지 않았으면 null이다.")
                AppliedCartCouponResponse cartCoupon,
        List<CombinationItemResponse> items) {}
