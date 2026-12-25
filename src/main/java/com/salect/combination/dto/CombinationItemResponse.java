package com.salect.combination.dto;

import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.dto.WishlistItemResponse;
import io.swagger.v3.oas.annotations.media.Schema;

/** 조합에 든 위시리스트 상품 하나. */
public record CombinationItemResponse(
        Long wishlistItemId,
        @Schema(nullable = true) String brand,
        String name,
        ProductCategory category,
        int salePrice,
        boolean isMustBuy) {

    public static CombinationItemResponse from(WishlistItemResponse item) {
        return new CombinationItemResponse(
                item.id(),
                item.brand(),
                item.name(),
                item.category(),
                item.salePrice(),
                item.isMustBuy());
    }
}
