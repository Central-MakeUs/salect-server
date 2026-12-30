package com.salect.product.service;

import java.time.Instant;

/** 어느 시각에 본 상품의 판매가. */
record ObservedPrice(Long productId, int salePrice, Instant pricedAt) {}
