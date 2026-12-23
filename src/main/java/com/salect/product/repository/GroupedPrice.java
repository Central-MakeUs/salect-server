package com.salect.product.repository;

import java.time.LocalDate;

/** 묶인 상품 전체의 가격 기록 한 건과, 그 가격이 기록된 상품의 이름. */
public interface GroupedPrice {

    LocalDate getRecordedOn();

    int getSalePrice();

    String getProductName();
}
