package com.salect.purchase.dto;

import com.salect.combination.domain.SavedCombinationKind;
import com.salect.purchase.domain.Purchase;
import com.salect.purchase.domain.PurchaseAnswer;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;
import java.util.List;

/** 구매하러 간 조합 하나. 금액과 상품은 모두 구매하러 갈 때의 값이다. */
public record PurchaseResponse(
        Long id,
        SavedCombinationKind kind,
        @Schema(nullable = true, description = "구매하러 갈 때의 예산(원). 정하지 않았으면 null이다.") Integer budget,
        @Schema(description = "예상 결제 금액(원). items의 expectedPrice를 더한 값과 같다.") long paymentAmount,
        @Schema(description = "아낀 금액(원). 등급 할인과 주문 쿠폰 할인을 더한 값이고, 상품 쿠폰은 넣지 않는다.") long savedAmount,
        @Schema(description = "마지막으로 구매하러 간 시각.") Instant wentAt,
        @Schema(nullable = true, description = "조합대로 샀는지에 대한 답. 답하지 않았으면 null이다.")
                PurchaseAnswer answer,
        @Schema(nullable = true, description = "처음 답한 시각. 답을 바꿔도 그대로고, 답하지 않았으면 null이다.")
                Instant answeredAt,
        @Schema(description = "true면 팝업으로 묻지 않는다.") boolean isPromptHidden,
        List<PurchaseItemResponse> items) {

    public static PurchaseResponse from(Purchase purchase) {
        return new PurchaseResponse(
                purchase.getId(),
                purchase.getKind(),
                purchase.getBudget(),
                purchase.getPaymentAmount(),
                purchase.getSavedAmount(),
                purchase.getWentAt(),
                purchase.getAnswer(),
                purchase.getAnsweredAt(),
                purchase.isPromptHidden(),
                purchase.getItems().stream()
                        .map(item -> PurchaseItemResponse.from(item.getPlanned()))
                        .toList());
    }
}
