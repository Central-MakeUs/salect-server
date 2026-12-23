package com.salect.wishlist.dto;

import io.swagger.v3.oas.annotations.media.Schema;

/** 상품 하나의 담기 결과. previousSalePrice는 이미 담긴 상품의 판매가가 바뀐 때만 있다. */
public record WishlistAddResult(
        WishlistAddStatus status,
        @Schema(nullable = true) Integer previousSalePrice,
        WishlistItemResponse item) {}
