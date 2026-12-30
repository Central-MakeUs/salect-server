package com.salect.wishlist.dto;

import com.salect.pricing.domain.UnitPricing;
import com.salect.product.domain.ColorRule;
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
        PriceComparisonResponse priceComparison,
        @Schema(
                        nullable = true,
                        description =
                                "이 상품의 지금 가격(salePrice)이 회원의 확인을 기다릴 때만 있다."
                                        + " 확인했거나 가격을 고쳤거나 견줄 최근 180일 기록이 없으면 null이다.")
                PriceCheckResponse priceCheck,
        @Schema(
                        nullable = true,
                        description =
                                "캡처한 상품명에 적힌 색 그대로. 여러 색 묶음은 \"5 COLOR\"처럼 적힌 그대로고, 색이 없으면 null이다."
                                        + " 회원이 이름을 고쳐도 바뀌지 않는다.")
                String colorName,
        @Schema(
                        nullable = true,
                        description =
                                "담았을 때와 판매가가 다르고 바뀐 지 7일이 넘지 않았을 때만 있다."
                                        + " 회원이 직접 고친 가격이거나 확인을 기다리는 가격이면 null이다.")
                PriceChangeResponse priceChange) {

    /** 가격 기록과 비교하는 지금 가격. 비교 결과를 구할 때와 그 결과를 읽을 때 같은 가격을 보도록 여기에서만 정한다. */
    public int comparedPrice() {
        return salePrice;
    }

    /** 비교한 가격이 기록된 최저가보다 싼지. 할인율은 반올림한 값이라 쓰지 않는다. 가격 기록이 부족하면 false다. */
    public boolean hasPriceBelowLowest() {
        Integer lowestPrice = priceComparison.lowestPrice();
        return lowestPrice != null && comparedPrice() < lowestPrice;
    }

    /** priceCheck는 확인을 기다리는 가격이 아니면 null이다. */
    public WishlistItemResponse withPriceRecords(
            PriceComparison comparison, PriceCheckResponse priceCheck) {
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
                PriceComparisonResponse.from(comparison),
                priceCheck,
                colorName,
                priceChange);
    }

    /** 가격 비교와 보통 가격은 여러 상품을 한 번에 조회하므로 비워 두고, withPriceRecords로 채운다. */
    public static WishlistItemResponse from(
            WishlistItem item, UnitPricing unitPricing, Instant now) {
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
                null,
                null,
                ColorRule.split(product.getName()).colorName(),
                PriceChangeResponse.from(item, now));
    }
}
