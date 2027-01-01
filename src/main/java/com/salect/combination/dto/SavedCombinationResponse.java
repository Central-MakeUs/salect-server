package com.salect.combination.dto;

import com.salect.combination.domain.SavedCombinationKind;
import com.salect.pricing.dto.AppliedCartCouponResponse;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** 저장한 조합 하나와, 지금 가격·쿠폰·등급으로 다시 계산한 금액. */
public record SavedCombinationResponse(
        Long id,
        SavedCombinationKind kind,
        @Schema(description = "마지막으로 저장하거나 상품을 바꾼 시각.") Instant savedAt,
        @Schema(nullable = true, description = "저장할 때의 예산(원). 정하지 않았으면 null이다.") Integer budget,
        @Schema(description = "예상 결제 금액(원). items의 expectedPrice를 더한 값과 같다.") long paymentAmount,
        @Schema(description = "아낀 금액(원). 등급 할인과 주문 쿠폰 할인을 더한 값이고, 상품 쿠폰은 넣지 않는다.") long savedAmount,
        @Schema(nullable = true, description = "저장할 때의 예산에서 남는 금액(원). 예산을 넘으면 음수, 예산이 없으면 null이다.")
                Long remainingBudget,
        @Schema(description = "등급 할인으로 아낀 금액(원).") long gradeDiscountAmount,
        @Schema(description = "주문 쿠폰(cartCoupon)으로 아낀 금액(원).") long cartCouponDiscountAmount,
        @Schema(description = "저장한 뒤 위시리스트에서 지워 빠진 상품이 있는지.") boolean isItemRemoved,
        @Schema(nullable = true, description = "적용한 주문 쿠폰(행사 쿠폰이나 보유 쿠폰). 쓰지 않았으면 null이다.")
                AppliedCartCouponResponse cartCoupon,
        List<CombinationItemResponse> items,
        @Schema(
                        nullable = true,
                        description =
                                "같은 budget으로 다시 추천한 같은 kind의 조합. 저장한 상품의 가격, 쿠폰, 등급이 바뀌었고"
                                        + " 5,000원 이상이거나 3% 이상 쌀 때만 있고, 없으면 null이다. 저장한 조합 조회에만 있고, 저장과 상품 바꾸기의 응답에서는 항상 null이다.")
                CheaperCombinationResponse cheaperCombination) {}
