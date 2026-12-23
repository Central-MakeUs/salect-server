package com.salect.product.service;

import java.time.LocalDate;

/** 가격 기록 한 건. 같은 날 같은 판매가는 한 건이다. colorName은 상품명에 색이 없으면 null이다. */
public record RecordedPrice(LocalDate recordedOn, int salePrice, String colorName) {}
