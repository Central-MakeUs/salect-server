package com.salect.wishlist.dto;

import com.salect.product.domain.PriceLevel;
import com.salect.product.domain.PriceReliability;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;
import java.util.List;

/** 위시리스트 상품 하나의 가격 비교와 가격 기록. INSUFFICIENT면 최저·최고, 할인율, priceLevel, priceRange는 null이다. */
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
        @Schema(
                        nullable = true,
                        description =
                                "지금 판매가가 보통 가격에 견줘 저렴한 편(CHEAP), 평이한 편(AVERAGE), 비싼 편(EXPENSIVE)인지."
                                        + " SUFFICIENT가 아니거나 보통 가격이 없어 판단할 수 없으면 null이다.")
                PriceLevel priceLevel,
        @Schema(
                        nullable = true,
                        description =
                                "지금 판매가까지 넣은 최저가와 최고가. INSUFFICIENT면 null이다."
                                        + " 바깥의 lowestPrice, highestPrice는 지금 가격과 같은 기록을 뺀 비교용 값이라 다를 수 있다.")
                WishlistPriceRangeResponse priceRange,
        boolean isOtherColorIncluded,
        List<WishlistPriceRecordResponse> records) {}
