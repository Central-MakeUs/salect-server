package com.salect.product.service;

/** 캡처에서 읽은 상품. 브랜드와 상품명은 정리한 값이고, 브랜드는 없을 수 있다(null). */
public record ProductCandidate(String brand, String name) {}
