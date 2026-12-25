package com.salect.combination.domain;

import com.salect.wishlist.domain.ProductCategory;

/** 조합에 담을 상품. discountRate는 가격 기록과 비교한 실제 할인율이고, 기록이 부족하면 0이다. */
public record CombinationItem(
        Long wishlistItemId,
        ProductCategory category,
        int salePrice,
        int discountRate,
        boolean isMustBuy) {}
