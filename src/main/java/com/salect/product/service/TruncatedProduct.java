package com.salect.product.service;

import com.salect.product.domain.Product;

/**
 * 잘린 이름으로 찾은 공용 상품.
 *
 * @param matched 이름이 맞는 상품이 하나뿐일 때 그 상품. 없거나 여럿이면 null이다.
 * @param truncated 이름이 "앞부분..."인 상품. 아직 없으면 null이다.
 */
public record TruncatedProduct(Product matched, Product truncated) {}
