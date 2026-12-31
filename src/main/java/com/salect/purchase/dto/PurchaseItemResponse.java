package com.salect.purchase.dto;

import com.salect.purchase.domain.PlannedItem;
import com.salect.wishlist.domain.ProductCategory;
import io.swagger.v3.oas.annotations.media.Schema;

/** 구매하러 간 조합에 든 상품 하나. 상품과 가격은 모두 구매하러 갈 때의 값이다. */
public record PurchaseItemResponse(
        @Schema(nullable = true, description = "위시리스트 상품 번호. 그 뒤 위시리스트에서 지웠으면 null이다.")
                Long wishlistItemId,
        @Schema(nullable = true) String brand,
        String name,
        ProductCategory category,
        @Schema(description = "판매가(원). 화면의 판매가는 couponPrice이고, null이면 이 값이다.") int salePrice,
        @Schema(nullable = true, description = "상품 쿠폰을 적용한 가격(원). 없으면 null이다.") Integer couponPrice,
        @Schema(description = "추가 할인 예상가(원). 상품 쿠폰, 등급 할인, 주문 쿠폰 할인의 몫을 뺀 값이다.") int expectedPrice,
        boolean isMustBuy) {

    static PurchaseItemResponse from(PlannedItem item) {
        return new PurchaseItemResponse(
                item.wishlistItemId(),
                item.brand(),
                item.name(),
                item.category(),
                item.salePrice(),
                item.couponPrice(),
                item.expectedPrice(),
                item.isMustBuy());
    }
}
