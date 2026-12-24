package com.salect.product.service;

/** 이상한 가격인지 확인할 상품과 판매가. */
public record ProductPrice(Long productId, int salePrice) {}
