package com.salect.product.service;

import java.time.Instant;

/** 가격 기록과 비교할 회원의 지금 판매가. pricedAt은 그 가격이 정해진 시각이다. */
public record CurrentPrice(Long productId, int salePrice, Instant pricedAt) {}
