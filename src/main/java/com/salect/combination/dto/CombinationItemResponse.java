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
        @Schema(description = "판매가(원). 화면의 판매가는 couponPrice이고, null이면 이 값이다.") int salePrice,
        @Schema(nullable = true, description = "상품 쿠폰을 적용한 가격(원). 없으면 null이다.") Integer couponPrice,
        @Schema(description = "추가 할인 예상가(원). 상품 쿠폰, 등급 할인, 주문 쿠폰 할인의 몫을 뺀 값이다.") int expectedPrice,
        boolean isMustBuy) {

    public static CombinationItemResponse from(WishlistItemResponse item, int expectedPrice) {
        return new CombinationItemResponse(
                item.id(),
                item.brand(),
                item.name(),
                item.category(),
                item.salePrice(),
                item.couponPrice(),
                expectedPrice,
                item.isMustBuy());
    }
}
