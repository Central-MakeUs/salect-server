package com.salect.wishlist.dto;

import com.salect.product.domain.PriceReliability;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;

/** 위시리스트 상품 하나의 가격 비교와 가격 기록. INSUFFICIENT면 최저·최고와 할인율은 null이다. */
public record WishlistPriceRecordsResponse(
        PriceReliability reliability,
        int recordCount,
        @Schema(nullable = true) Integer lowestPrice,
        @Schema(nullable = true) LocalDate lowestRecordedOn,
        @Schema(nullable = true) String lowestColorName,
        @Schema(nullable = true) Integer highestPrice,
        @Schema(nullable = true) LocalDate highestRecordedOn,
        @Schema(nullable = true) String highestColorName,
        @Schema(nullable = true) Integer discountRate,
        boolean isOtherColorIncluded,
        List<WishlistPriceRecordResponse> records) {}
