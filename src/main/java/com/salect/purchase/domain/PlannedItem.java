package com.salect.purchase.domain;

import com.salect.wishlist.domain.ProductCategory;
import jakarta.persistence.Column;
import jakarta.persistence.Embeddable;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;

/** 구매하러 갈 때의 상품과 가격. 그 뒤 위시리스트에서 지운 상품이면 wishlistItemId가 null이다. */
@Embeddable
public record PlannedItem(
        Long wishlistItemId,
        String brand,
        @Column(nullable = false) String name,
        @Enumerated(EnumType.STRING) @Column(nullable = false) ProductCategory category,
        @Column(nullable = false) int salePrice,
        Integer couponPrice,
        @Column(nullable = false) int expectedPrice,
        @Column(nullable = false) boolean isMustBuy) {}
