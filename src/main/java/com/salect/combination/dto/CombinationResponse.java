package com.salect.combination.dto;

import com.salect.combination.domain.CombinationKind;
import com.salect.pricing.dto.AppliedCartCouponResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 추천 조합 하나와 그 금액. */
public record CombinationResponse(
        CombinationKind kind,
        @Schema(description = "예상 결제 금액(원). items의 expectedPrice를 더한 값과 같다.") long paymentAmount,
        @Schema(description = "아낀 금액(원). 등급 할인과 주문 쿠폰 할인을 더한 값이고, 상품 쿠폰은 넣지 않는다.") long savedAmount,
        @Schema(description = "남는 예산(원). 예산을 넘으면 음수다.") long remainingBudget,
        @Schema(description = "등급 할인으로 아낀 금액(원).") long gradeDiscountAmount,
        @Schema(description = "주문 쿠폰(cartCoupon)으로 아낀 금액(원).") long cartCouponDiscountAmount,
        @Schema(nullable = true, description = "적용한 주문 쿠폰(행사 쿠폰이나 보유 쿠폰). 쓰지 않았으면 null이다.")
                AppliedCartCouponResponse cartCoupon,
        @Schema(
                        description =
                                "items 중 지금 판매가가 기록된 최저가보다 싼 상품 수. 같은 가격과 가격 기록이 부족한 상품은 세지"
                                        + " 않는다. 없으면 0이다.")
                int belowLowestPriceCount,
        @Schema(
                        nullable = true,
                        description =
                                "cartCoupon이 끝난 뒤 같은 예산으로 담을 수 있는 최다 상품 수. kind가 MAX_COUNT일 때만"
                                        + " 있다. cartCoupon이 없거나 보유 쿠폰(OWNED)이거나, 쿠폰이 끝나면 예산에 드는"
                                        + " 조합이 없으면 null이다.")
                Integer itemCountAfterCouponEnds,
        @Schema(
                        nullable = true,
                        description =
                                "cartCoupon이 끝난 뒤 같은 예산으로 다시 고른 VARIETY의 분류 수. kind가 VARIETY일 때만 있다."
                                        + " cartCoupon이 없거나 보유 쿠폰(OWNED)이거나, 쿠폰이 끝나면 예산에 드는 조합이"
                                        + " 없으면 null이다.")
                Integer categoryCountAfterCouponEnds,
        List<CombinationItemResponse> items) {}
