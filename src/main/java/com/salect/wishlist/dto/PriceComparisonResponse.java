package com.salect.wishlist.dto;

import com.salect.product.domain.PriceReliability;
import com.salect.product.service.PriceComparison;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;

/** 지금 판매가와 기록된 최저가의 비교. INSUFFICIENT면 나머지는 null이다. */
public record PriceComparisonResponse(
        PriceReliability reliability,
        @Schema(nullable = true) Integer lowestPrice,
        @Schema(nullable = true) LocalDate lowestRecordedOn,
        @Schema(nullable = true) Integer discountRate) {

    public static PriceComparisonResponse from(PriceComparison comparison) {
        return new PriceComparisonResponse(
                comparison.reliability(),
                comparison.lowestPrice(),
                comparison.lowestRecordedOn(),
                comparison.discountRate());
    }
}
