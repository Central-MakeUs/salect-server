package com.salect.product.service;

import java.time.Instant;

/** 가격 기록과 비교할 지금 판매가. pricedAt은 그 가격이 정해진 시각이다. */
public record CurrentPrice(PriceHistoryKey historyKey, int salePrice, Instant pricedAt) {

    /** 이미 있는 상품의 가격. */
    public CurrentPrice(Long productId, int salePrice, Instant pricedAt) {
        this(new PriceHistoryKey(productId, null), salePrice, pricedAt);
    }

    Long productId() {
        return historyKey.productId();
    }

    String priceGroupKey() {
        return historyKey.priceGroupKey();
    }
}
