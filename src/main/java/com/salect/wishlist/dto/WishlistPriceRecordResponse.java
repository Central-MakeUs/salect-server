package com.salect.wishlist.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import java.time.LocalDate;

/** 가격 기록 한 건. 누가 남겼는지와 원래 상품명은 담지 않는다. */
public record WishlistPriceRecordResponse(
        LocalDate recordedOn,
        int salePrice,
        @Schema(nullable = true) String colorName,
        @Schema(nullable = true) Integer changeAmount,
        boolean isAddedDay,
        boolean isLowest,
        boolean isHighest) {}
