package com.salect.product.service;

/**
 * 값이 같으면 같은 상품이다. 이름에서 공백과 _를 빼고 비교하며, 잘린 이름과 전체 이름은 섞이지 않는다. {@link ProductCandidate#identity()}로
 * 만든다.
 */
public record ProductIdentity(String brand, String spacelessName, boolean isTruncated) {}
