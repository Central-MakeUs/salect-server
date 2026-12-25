package com.salect.combination.domain;

import java.util.List;

/** 함께 살 상품과 그 금액. */
public record Combination(List<CombinationItem> items, CartPrice price) {

    public static Combination of(List<CombinationItem> items, CartDiscount discount) {
        return new Combination(items, discount.price(totalOf(items), items.size()));
    }

    static long totalOf(List<CombinationItem> items) {
        return items.stream().mapToLong(CombinationItem::salePrice).sum();
    }
}
