package com.salect.combination.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 위시리스트에 담은 상품을 모두 샀을 때의 금액. */
public record WishlistAmountResponse(
        int itemCount,
        @Schema(description = "모두 샀을 때의 예상 결제 금액(원).") long paymentAmount,
        @Schema(nullable = true, description = "모두 사고 남는 예산(원). 예산을 넘으면 음수, 예산이 없으면 null이다.")
                Long remainingBudget) {}
