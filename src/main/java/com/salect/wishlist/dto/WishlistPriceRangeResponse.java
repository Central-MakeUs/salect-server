package com.salect.wishlist.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 지금 판매가까지 넣은 최저가와 최고가. 색은 그 가격의 색이다. */
public record WishlistPriceRangeResponse(
        int lowestPrice,
        @Schema(nullable = true) String lowestColorName,
        int highestPrice,
        @Schema(nullable = true) String highestColorName) {}
