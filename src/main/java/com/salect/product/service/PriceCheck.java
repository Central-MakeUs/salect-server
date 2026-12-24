package com.salect.product.service;

/** 판매가를 보통 가격과 견준 결과. 견줄 최근 기록이 없으면 usualPrice는 null이고 isOutlier는 false다. */
public record PriceCheck(Integer usualPrice, boolean isOutlier) {}
