package com.salect.product.domain;

/**
 * 상품명에서 색을 뺀 결과.
 *
 * @param key 색만 다른 상품끼리 같아지는 비교용 이름. 화면에 보여 주지 않는다.
 * @param colorName 상품명에 적힌 표기 그대로의 색 이름. 색이 없으면 null이다.
 */
public record ColorlessName(String key, String colorName) {}
