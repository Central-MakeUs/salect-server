package com.salect.product.service;

import java.time.Instant;

/** 회원이 캡처한 상품 가격. 쿠폰가는 없을 수 있다(null). */
public record CapturedPrice(
        Long productId, int salePrice, Integer couponPrice, Instant capturedAt) {}
