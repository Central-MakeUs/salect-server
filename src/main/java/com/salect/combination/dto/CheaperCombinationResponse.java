package com.salect.combination.dto;

import com.salect.combination.domain.CartPrice;
import com.salect.combination.domain.Combination;
import com.salect.combination.domain.DiscountBreakdown;
import com.salect.pricing.dto.AppliedCartCouponResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 저장한 조합보다 싸게 살 수 있는 같은 종류의 추천 조합과 그 금액. */
public record CheaperCombinationResponse(
        @Schema(description = "예상 결제 금액(원). items의 expectedPrice를 더한 값과 같다.") long paymentAmount,
        @Schema(description = "아낀 금액(원). 등급 할인과 주문 쿠폰 할인을 더한 값이고, 상품 쿠폰은 넣지 않는다.") long savedAmount,
        @Schema(description = "저장한 조합의 budget에서 남는 금액(원).") long remainingBudget,
        @Schema(description = "등급 할인으로 아낀 금액(원).") long gradeDiscountAmount,
        @Schema(description = "주문 쿠폰(cartCoupon)으로 아낀 금액(원).") long cartCouponDiscountAmount,
        @Schema(nullable = true, description = "적용한 주문 쿠폰(행사 쿠폰이나 보유 쿠폰). 쓰지 않았으면 null이다.")
                AppliedCartCouponResponse cartCoupon,
        List<CombinationItemResponse> items) {

    /**
     * @param budget 저장한 조합의 예산
     */
    public static CheaperCombinationResponse of(
            Combination combination, int budget, List<CombinationItemResponse> items) {
        CartPrice price = combination.price();
        DiscountBreakdown discounts = combination.discounts();
        return new CheaperCombinationResponse(
                price.paymentAmount(),
                price.savedAmount(),
                budget - price.paymentAmount(),
                discounts.gradeDiscountAmount(),
                discounts.cartCouponDiscountAmount(),
                AppliedCartCouponResponse.from(price.coupon()),
                items);
    }
}
