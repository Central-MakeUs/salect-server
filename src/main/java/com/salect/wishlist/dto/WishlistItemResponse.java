package com.salect.wishlist.dto;

import com.salect.pricing.domain.UnitPricing;
import com.salect.product.domain.Product;
import com.salect.product.service.PriceComparison;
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
        @Schema(description = "등급 할인액(원). 등급을 정하지 않았거나 할인율이 0%면 0이다.") int gradeDiscountAmount,
        @Schema(description = "추가 할인 예상가(원). 상품 쿠폰과 등급 할인만 뺀 값이고 주문 쿠폰은 넣지 않는다.") int expectedPrice,
        @Schema(nullable = true) String optionText,
        boolean isMustBuy,
        Instant addedAt,
        PriceComparisonResponse priceComparison) {

    public WishlistItemResponse withPriceComparison(PriceComparison comparison) {
        return new WishlistItemResponse(
                id,
                brand,
                name,
                category,
                subCategory,
                salePrice,
                couponPrice,
                gradeDiscountAmount,
                expectedPrice,
                optionText,
                isMustBuy,
                addedAt,
                PriceComparisonResponse.from(comparison));
    }

    /** 가격 비교는 여러 상품을 한 번에 조회하므로 비워 두고, withPriceComparison으로 채운다. */
    public static WishlistItemResponse from(WishlistItem item, UnitPricing unitPricing) {
        Product product = item.getProduct();
        return new WishlistItemResponse(
                item.getId(),
                product.getBrand(),
                item.getDisplayName(),
                item.getCategory(),
                item.getSubCategory(),
                item.getSalePrice(),
                item.getCouponPrice(),
                unitPricing.gradeDiscountAmount(item.getSalePrice(), item.getCouponPrice()),
                unitPricing.unitPrice(item.getSalePrice(), item.getCouponPrice()),
                item.getOptionText(),
                item.isMustBuy(),
                item.getAddedAt(),
                null);
    }
}
