package com.salect.combination.dto;

import com.salect.combination.domain.CombinationKind;
import io.swagger.v3.oas.annotations.media.Schema;
import java.util.List;

/** 예시 조합 하나와 그 금액. */
public record SampleCombinationResponse(
        CombinationKind kind,
        @Schema(description = "예상 결제 금액(원). items의 expectedPrice를 더한 값과 같다.") long paymentAmount,
        @Schema(description = "아낀 금액(원). 판매가 합계에서 예상 결제 금액을 뺀 값이다.") long savedAmount,
        @Schema(description = "남는 예산(원).") long remainingBudget,
        @Schema(nullable = true, description = "적용한 행사 쿠폰. 쓰지 않았으면 null이다.")
                AppliedCartCouponResponse cartCoupon,
        List<SampleCombinationItemResponse> items) {}
