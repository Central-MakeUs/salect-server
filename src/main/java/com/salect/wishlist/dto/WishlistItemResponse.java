package com.salect.wishlist.dto;

import com.salect.product.domain.Product;
import com.salect.wishlist.domain.ProductCategory;
import com.salect.wishlist.domain.WishlistItem;
import io.swagger.v3.oas.annotations.media.Schema;
import java.time.Instant;

/** 위시리스트 상품 하나. 회원이 이름을 고쳤으면 name은 고친 이름이다. */
public record WishlistItemResponse(
        Long id,
        @Schema(nullable = true) String brand,
        String name,
        ProductCategory category,
        @Schema(nullable = true) String subCategory,
        int salePrice,
        @Schema(nullable = true) Integer couponPrice,
        @Schema(nullable = true) String optionText,
        boolean isMustBuy,
        Instant addedAt) {

    public static WishlistItemResponse from(WishlistItem item) {
        Product product = item.getProduct();
        return new WishlistItemResponse(
                item.getId(),
                product.getBrand(),
                item.getDisplayName(),
                item.getCategory(),
                item.getSubCategory(),
                item.getSalePrice(),
                item.getCouponPrice(),
                item.getOptionText(),
                item.isMustBuy(),
                item.getAddedAt());
    }
}
