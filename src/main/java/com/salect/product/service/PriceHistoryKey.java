package com.salect.product.service;

/**
 * 어떤 가격 기록과 비교할지 정하는 값. 아직 없는 상품이면 productId가 null이고, priceGroupKey가 같은 상품의 기록과만 비교한다. 상품에 저장된 묶음
 * 값이 있으면 priceGroupKey 대신 그 값을 쓴다.
 */
public record PriceHistoryKey(Long productId, String priceGroupKey) {}
